pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        // 本机离线镜像：glasmio-icons 的 AAR 有 75MB，从 Maven Central 下会卡死，
        // 预先放到 ~/.gradle/local-m2 后从这里取。目录不存在（如 CI）就跳过，不影响正常解析。
        val localM2 = File(System.getProperty("user.home"), ".gradle/local-m2")
        if (localM2.isDirectory) maven { url = uri(localM2) }
        google()
        mavenCentral()
        // libsu 只发布在 JitPack（root 执行的事实标准库）
        maven("https://jitpack.io")
    }
}

rootProject.name = "HyperMount"
include(":app")
