#include <jni.h>
#include <android/log.h>
#include <string>
#include <vector>
#include <cstdlib>
#include <unistd.h>
#include <sys/wait.h>

#define LOG_TAG "GameRunnerJNI"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

static std::string sanitizeAscii(const char* raw, ssize_t len) {
    std::string out;
    out.reserve(len);
    for (ssize_t i = 0; i < len; ++i) {
        unsigned char c = static_cast<unsigned char>(raw[i]);
        if (c == '\n' || c == '\r' || c == '\t' || (c >= 0x20 && c <= 0x7E)) {
            out.push_back(static_cast<char>(c));
        } else {
            out.push_back('?');
        }
    }
    return out;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_example_gamerunner_NativeBridge_getRuntimeInfo(JNIEnv* env, jobject /* thiz */) {
    std::string info = "Native Game Runner NDK Bridge Ready (ARM64)";
    LOGI("%s", info.c_str());
    return env->NewStringUTF(info.c_str());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_example_gamerunner_NativeBridge_launchWithRuntime(
        JNIEnv* env,
        jobject /* thiz */,
        jstring proot_path,
        jstring proot_loader_path,
        jstring proot_tmp_dir,
        jstring rootfs_dir,
        jstring box64_path,
        jstring wine_path,
        jstring exe_path,
        jstring work_dir,
        jstring dx_wrapper,
        jstring graphics_driver,
        jboolean show_fps,
        jstring resolution,
        jobject callback) {

    const char* proot = env->GetStringUTFChars(proot_path, nullptr);
    const char* loader = env->GetStringUTFChars(proot_loader_path, nullptr);
    const char* tmp_dir = env->GetStringUTFChars(proot_tmp_dir, nullptr);
    const char* rootfs = env->GetStringUTFChars(rootfs_dir, nullptr);
    const char* box64 = env->GetStringUTFChars(box64_path, nullptr);
    const char* wine = env->GetStringUTFChars(wine_path, nullptr);
    const char* exe = env->GetStringUTFChars(exe_path, nullptr);
    const char* cwd = env->GetStringUTFChars(work_dir, nullptr);
    const char* dx = env->GetStringUTFChars(dx_wrapper, nullptr);
    const char* drv = env->GetStringUTFChars(graphics_driver, nullptr);
    const char* res = env->GetStringUTFChars(resolution, nullptr);

    LOGI("Meluncurkan %s (res=%s, fps=%d)", exe, res, show_fps ? 1 : 0);

    int pipefd[2];
    if (pipe(pipefd) != 0) {
        pipefd[0] = -1;
        pipefd[1] = -1;
    }

    pid_t pid = fork();
    int exit_code = -1;

    if (pid == 0) {
        if (pipefd[0] != -1) close(pipefd[0]);
        if (pipefd[1] != -1) {
            dup2(pipefd[1], STDOUT_FILENO);
            dup2(pipefd[1], STDERR_FILENO);
            close(pipefd[1]);
        }

        bool is_turnip = (std::string(drv).find("Turnip") != std::string::npos);
        bool is_dxvk = (std::string(dx) == "DXVK");

        setenv("PROOT_LOADER", loader, 1);
        setenv("PROOT_TMP_DIR", tmp_dir, 1);
        setenv("DISPLAY", "127.0.0.1:0", 1);
        setenv("HOME", "/root", 1);
        setenv("TMPDIR", "/tmp", 1);
        setenv("WINEPREFIX", "/root/.wine", 1);
        setenv("WINESERVER", "/opt/wine/bin/wineserver", 1);
        setenv("PATH", "/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin:/opt/wine/bin", 1);

        // Konfigurasi Driver GPU: Turnip KGSL (Adreno) vs llvmpipe hemat RAM
        if (!is_turnip) {
            setenv("LIBGL_ALWAYS_SOFTWARE", "1", 1);
            setenv("LIBGL_DRIVERS_PATH", "/usr/lib/aarch64-linux-gnu/dri", 1);
            setenv("LP_NUM_THREADS", "2", 1);
            setenv("MESA_NO_ERROR", "1", 1);
            setenv("MESA_GLSL_CACHE_MAX_SIZE", "32M", 1);
        } else {
            unsetenv("LIBGL_ALWAYS_SOFTWARE");
            unsetenv("MESA_LOADER_DRIVER_OVERRIDE");
            setenv("LIBGL_DRIVERS_PATH", "/usr/lib/aarch64-linux-gnu/dri", 1);
            setenv("VK_ICD_FILENAMES", "/usr/local/turnip/share/vulkan/icd.d/freedreno_icd.aarch64.json", 1);
            setenv("TU_DEBUG", "noconform", 1);
            setenv("MESA_VK_WSI_PRESENT_MODE", "immediate", 1);
        }

        // Optimasi Box64/Box32 stabil untuk Unity multi-thread
        setenv("BOX64_DYNAREC", "1", 1);
        setenv("BOX64_LOG", "0", 1);
        setenv("BOX64_NOBANNER", "1", 1);
        setenv("BOX64_DYNAREC_BIGBLOCK", "1", 1);
        setenv("BOX64_DYNAREC_CALLRET", "0", 1);
        setenv("BOX64_DYNAREC_STRONGMEM", "1", 1);
        setenv("BOX64_DYNAREC_FASTNAN", "1", 1);
        setenv("BOX64_DYNAREC_FASTROUND", "1", 1);
        setenv("BOX64_DYNAREC_WAIT", "1", 1);

        // Ringankan Wine & tampilkan hanya error DLL jika ada
        setenv("WINEESYNC", "1", 1);
        setenv("WINEDEBUG", "err+module", 1);
        setenv("STAGING_SHARED_MEMORY", "0", 1);
        setenv("WINE_LARGE_ADDRESS_AWARE", "1", 1);

        // Pisahkan jalur DLL DXVK (native di system32/syswow64) vs WineD3D (builtin)
        if (is_dxvk) {
            setenv("WINEDLLPATH", "/opt/wine/lib/wine", 1);
            setenv("WINEDLLOVERRIDES", "d3d11,d3d10core,d3d9,dxgi=n;mscoree,mshtml=", 1);
            setenv("DXVK_STATE_CACHE", "1", 1);
            setenv("DXVK_STATE_CACHE_PATH", "/root/.cache/dxvk", 1);
            setenv("DXVK_LOG_LEVEL", "info", 1);
        } else {
            setenv("WINEDLLPATH", "/opt/wine/lib/wine", 1);
            setenv("WINEDLLOVERRIDES", "d3d11,d3d10core,d3d9,dxgi=b;mscoree,mshtml=", 1);
        }

        if (show_fps == JNI_TRUE) {
            if (is_dxvk) {
                setenv("DXVK_HUD", "fps,devinfo", 1);
            } else {
                setenv("GALLIUM_HUD", "fps", 1);
            }
        }

        std::string bind_game = std::string(cwd) + ":/mnt/game";
        std::string bind_shm = std::string(rootfs) + "/tmp:/dev/shm";
        std::string guest_wine = (std::string(wine).find("wine64") != std::string::npos)
            ? "/opt/wine/bin/wine64"
            : "/opt/wine/bin/wine";

        // Bersihkan socket wineserver bekas crash & cek keutuhan .wine sebelum init
        std::string wine_cmd =
            "mkdir -p /tmp /root/.cache/dxvk && chmod 1777 /tmp && "
            "rm -rf /tmp/.wine-* && "
            "if [ ! -f /root/.wine/system.reg ] || "
            "[ ! -f /root/.wine/drive_c/windows/system32/kernel32.dll ] || "
            "[ ! -f /root/.wine/drive_c/windows/system32/win32u.dll ] || "
            "[ ! -f /root/.wine/drive_c/windows/syswow64/kernel32.dll ] || "
            "[ ! -f /root/.wine/drive_c/windows/syswow64/win32u.dll ] || "
            "[ ! -f /root/.wine/drive_c/windows/syswow64/ucrtbase.dll ] || "
            "[ ! -f /root/.wine/drive_c/windows/syswow64/user32.dll ]; then "
            "rm -rf /root/.wine; fi && "
            "mkdir -p /root/.wine && chmod 700 /root/.wine && "
            "if [ ! -f /root/.wine/system.reg ]; then "
            "{ /usr/local/bin/box64 /opt/wine/bin/wineserver -f -p30 & } && sleep 2 && "
            "WINEDLLOVERRIDES='mscoree,mshtml=' /usr/local/bin/box64 " + guest_wine + " wineboot --init && "
            "/usr/local/bin/box64 /opt/wine/bin/wineserver -w; fi && "
            "{ /usr/local/bin/box64 /opt/wine/bin/wineserver -f -p30 & } && sleep 2 && ";

        if (is_dxvk) {
            wine_cmd += "cp -f /opt/dxvk/x86_64-windows/*.dll /root/.wine/drive_c/windows/system32/ && "
                        "cp -f /opt/dxvk/i386-windows/*.dll /root/.wine/drive_c/windows/syswow64/ && ";
        }
        wine_cmd += "/usr/local/bin/box64 " + guest_wine + " ";

        if (std::string(res) != "Native") {
            wine_cmd += "explorer /desktop=GameRunner," + std::string(res) + " ";
        }
        if (is_dxvk) {
            wine_cmd += "\"" + std::string(exe) + "\" -force-d3d11 -nolog";
        } else {
            wine_cmd += "\"" + std::string(exe) + "\" -force-glcore -nolog";
        }

        std::vector<char*> args = {
            const_cast<char*>(proot),
            const_cast<char*>("--kill-on-exit"),
            const_cast<char*>("--link2symlink"),
            const_cast<char*>("-0"),
            const_cast<char*>("-r"), const_cast<char*>(rootfs),
            const_cast<char*>("-w"), const_cast<char*>("/mnt/game"),
            const_cast<char*>("-b"), const_cast<char*>("/dev"),
            const_cast<char*>("-b"), const_cast<char*>("/proc"),
            const_cast<char*>("-b"), const_cast<char*>("/sys"),
            const_cast<char*>("-b"), const_cast<char*>(bind_shm.c_str()),
            const_cast<char*>("-b"), const_cast<char*>(bind_game.c_str()),
            const_cast<char*>("/bin/sh"),
            const_cast<char*>("-c"),
            const_cast<char*>(wine_cmd.c_str()),
            nullptr
        };

        execvp(proot, args.data());
        _exit(127);
    } else if (pid > 0) {
        if (pipefd[1] != -1) close(pipefd[1]);

        jclass cbClass = callback ? env->GetObjectClass(callback) : nullptr;
        jmethodID cbMethod = cbClass ? env->GetMethodID(cbClass, "onNativeLog", "(Ljava/lang/String;)V") : nullptr;

        if (pipefd[0] != -1) {
            char buf[1024];
            ssize_t n;
            while ((n = read(pipefd[0], buf, sizeof(buf))) > 0) {
                std::string clean = sanitizeAscii(buf, n);
                LOGI("%s", clean.c_str());
                if (cbMethod != nullptr) {
                    jstring jmsg = env->NewStringUTF(clean.c_str());
                    env->CallVoidMethod(callback, cbMethod, jmsg);
                    env->DeleteLocalRef(jmsg);
                }
            }
            close(pipefd[0]);
        }

        int status = 0;
        if (waitpid(pid, &status, 0) > 0) {
            if (WIFEXITED(status)) {
                exit_code = WEXITSTATUS(status);
            } else if (WIFSIGNALED(status)) {
                exit_code = 128 + WTERMSIG(status);
            }
        }
    } else {
        LOGE("Gagal melakukan fork() proses native");
        if (pipefd[0] != -1) close(pipefd[0]);
        if (pipefd[1] != -1) close(pipefd[1]);
    }

    env->ReleaseStringUTFChars(proot_path, proot);
    env->ReleaseStringUTFChars(proot_loader_path, loader);
    env->ReleaseStringUTFChars(proot_tmp_dir, tmp_dir);
    env->ReleaseStringUTFChars(rootfs_dir, rootfs);
    env->ReleaseStringUTFChars(box64_path, box64);
    env->ReleaseStringUTFChars(wine_path, wine);
    env->ReleaseStringUTFChars(exe_path, exe);
    env->ReleaseStringUTFChars(work_dir, cwd);
    env->ReleaseStringUTFChars(dx_wrapper, dx);
    env->ReleaseStringUTFChars(graphics_driver, drv);
    env->ReleaseStringUTFChars(resolution, res);

    return exit_code;
}
