#include <jni.h>
#include <android/log.h>
#include <string>
#include <cstdlib>
#include <unistd.h>
#include <sys/wait.h>

#define LOG_TAG "GameRunnerJNI"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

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
        jstring graphics_driver) {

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

    LOGI("Meluncurkan %s ke DISPLAY=:0 (driver=%s, dx=%s)", exe, drv, dx);

    pid_t pid = fork();
    int exit_code = -1;

    if (pid == 0) {
        if (chdir(cwd) != 0) {
            _exit(126);
        }

        setenv("PROOT_LOADER", loader, 1);
        setenv("PROOT_TMP_DIR", tmp_dir, 1);
        setenv("DISPLAY", ":0", 1);
        setenv("HOME", "/root", 1);
        setenv("PATH", "/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin:/opt/wine/bin", 1);
        setenv("BOX64_DYNAREC", "1", 1);
        setenv("WINEDEBUG", "-all", 1);
        setenv("RUNNER_DX_WRAPPER", dx, 1);
                if (std::string(dx) == "DXVK") {
            setenv("WINEDLLOVERRIDES", "d3d11,d3d10core,d3d9,dxgi=n,b", 1);
                }
        
        setenv("RUNNER_GRAPHICS_DRIVER", drv, 1);

        std::string bind_arg = std::string(cwd) + ":/mnt/game";
        char* const argv[] = {
            const_cast<char*>(proot),
            const_cast<char*>("--kill-on-exit"),
            const_cast<char*>("--link2symlink"),
            const_cast<char*>("-0"),
            const_cast<char*>("-r"), const_cast<char*>(rootfs),
            const_cast<char*>("-b"), const_cast<char*>("/dev"),
            const_cast<char*>("-b"), const_cast<char*>("/proc"),
            const_cast<char*>("-b"), const_cast<char*>("/sys"),
            const_cast<char*>("-b"), const_cast<char*>(bind_arg.c_str()),
            const_cast<char*>(box64),
            const_cast<char*>(wine),
            const_cast<char*>(exe),
            nullptr
        };

        execvp(proot, argv);
        _exit(127);
    } else if (pid > 0) {
        int status = 0;
        if (waitpid(pid, &status, 0) > 0 && WIFEXITED(status)) {
            exit_code = WEXITSTATUS(status);
        }
    } else {
        LOGE("Gagal melakukan fork() proses native");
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

    return exit_code;
}
