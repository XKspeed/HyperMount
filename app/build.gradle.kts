plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// 内测构建号：CI 传 -PbuildId=<run number> 写进 BuildConfig；正式发布不传 为空串
// 检查更新用它判断「内测通道有没有比手上这个更新的包」
val internalBuildId = (findProperty("buildId") as String?)?.trim().orEmpty()

// 构建时间戳（epoch 毫秒）：检查更新靠它分先后（同名内测包之间只能靠它区分）
// CI 传 -PbuildTime=<毫秒> 让包内值与清单里写下的完全一致；
// 本地构建不传就取这次配置的时间 免得手动打的包时间戳是 0
val buildTimeMs = (findProperty("buildTime") as String?)?.trim()?.toLongOrNull()
    ?: System.currentTimeMillis()

android {
    namespace = "com.xkspeed.HyperMount"
    compileSdk = 37
    // Compose 1.13 / miuix 0.9.5-rc 要求至少 37.2
    compileSdkMinor = 2

    defaultConfig {
        applicationId = "com.xkspeed.HyperMount"
        minSdk = 35
        targetSdk = 37
        versionCode = 46
        versionName = "1.5.1"

        buildConfigField("String", "BUILD_ID", "\"$internalBuildId\"")
        // 构建时间（毫秒）：清单里的 buildTime 就是这个值 两边对不上就说明不是同一份包
        buildConfigField("long", "BUILD_TIME", "${buildTimeMs}L")

        // 只打 arm64：HyperOS 机型全是 arm64-v8a，
        // 其余 ABI 的 .so（目前只有 androidx.graphics.path）白占体积
        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    signingConfigs {
        create("release") {
            storeFile = file("release-key.jks")
            // keytool（JDK 21 起）默认生成的是 PKCS12，尽管扩展名是 .jks。
            // 不显式声明类型时可能被按 JKS 解析，报
            // "Failed to read key ... Tag number over 30 is not supported"
            storeType = "pkcs12"
            // 优先读 CI 注入的环境变量；本地无环境变量时用默认值（与本地 keystore 一致）
            storePassword = System.getenv("KEY_STORE_PASSWORD") ?: "SysUI@Mount2026"
            keyAlias = System.getenv("KEY_ALIAS") ?: "systemuimount"
            keyPassword = System.getenv("KEY_PASSWORD") ?: "SysUI@Mount2026"
        }
    }

    buildTypes {
        debug {
            // 默认还是 debug 签名 日常调试不碰正式 keystore。
            // 加 -PreleaseSign=true 时换成正式签名：自测包能直接覆盖已装的正式版，
            // 用来完整验证「下载线上包 → 交给系统安装器」这条流程。
            if (findProperty("releaseSign") == "true") {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    androidResources {
        // glasmio-icons 的 aar 里带 72MB 的 SF Symbols 资源（assets/glasmio/sfcompose/*.sfc）。
        // 我们只在底栏用到三个名字，靠 GlasmioIconResolver 指到自己的矢量图，
        // 这些 .sfc 一个都用不上 —— 打包时整类忽略，别把 72MB 装进 APK。
        ignoreAssetsPattern =
            "!.svn:!.git:.*:!CVS:!thumbs.db:!picasa.ini:!*.scc:*~:*.sfc"
    }

    buildFeatures {
        compose = true
        // 设置页要显示应用版本（BuildConfig.VERSION_NAME）
        buildConfig = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
    }
}

dependencies {
    // activity 1.13.0 起才装配 navigationevent，否则 Miuix 的返回手势拦截会抛
    // IllegalStateException（No NavigationEventDispatcher was provided），启动即崩。
    // 与 ApkEditorMiuix / miuix-example 保持同一组合。
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.navigationevent:navigationevent-compose-android:1.1.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")

    // Miuix —— 小米 HyperOS 风格 UI（0.9.5-rc04）
    implementation("top.yukonga.miuix.kmp:miuix-core-android:0.9.5-rc04")
    implementation("top.yukonga.miuix.kmp:miuix-ui-android:0.9.5-rc04")
    implementation("top.yukonga.miuix.kmp:miuix-preference-android:0.9.5-rc04")
    implementation("top.yukonga.miuix.kmp:miuix-icons-symbol-android:0.9.5-rc04")
    implementation("top.yukonga.miuix.kmp:miuix-squircle-android:0.9.5-rc04")
    // 顶栏/底栏的实时模糊（示例 App 的 BlurredBar 依赖它）
    implementation("top.yukonga.miuix.kmp:miuix-blur-android:0.9.5-rc04")
    // 二级页转场 + 预测性返回（NavDisplay / NavTransitions）
    implementation("top.yukonga.miuix.kmp:miuix-nav-android:0.9.5-rc04")
    // 液态玻璃弹层：GlassBottomSheet / GlassDialog（material 为其传递依赖，显式列出固定版本）
    implementation("top.yukonga.miuix.kmp:miuix-material-android:0.9.5-rc04")
    implementation("top.yukonga.miuix.kmp:miuix-glass-android:0.9.5-rc04")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

    // 液态玻璃引擎：AGSL 渐进模糊 + 折射/内阴影/描边高光
    // 顶栏与底栏用的是 Sonify 的同款实现；backdrop 必须跟 shapes 对齐：
    // 1.0.5 调的是 shapes 1.0 的 cornerRadii，1.0.6 起才换成 corners（对应 shapes 1.2）
    implementation("io.github.kyant0:backdrop:1.0.6")
    implementation("io.github.kyant0:shapes:1.2.1")

    // libsu —— root 命令执行（topjohnwu，Magisk 作者，2.1k star）
    // 用它的常驻 shell，避免每条命令都 fork 一个 su 进程
    implementation("com.github.topjohnwu.libsu:core:6.0.0")

    // 7z 打包：快照批量导出打成 .7z。AAR 自带 arm64-v8a 的 native 库（16KB page 对齐），
    // 通过 JitPack 发布；abiFilters 只留 arm64，其余 ABI 的 .so 不会进包。
    implementation("com.github.omicronapps:7-Zip-JBinding-4Android:Release-16.02-2.03")

    // Glasmio —— iOS 27 Liquid Glass 风格 UI（主题页「UI 风格」切到 iOS 时用）
    // 只依赖发布版 AAR：玻璃渲染的 native 随 AAR 下发，宿主不需要 NDK 27.1
    implementation("io.github.neoruaa.glasmio:glasmio-scaffold:0.1.6")
    implementation("io.github.neoruaa.glasmio:glasmio-preference:0.1.6")
    implementation("io.github.neoruaa.glasmio:glasmio-icons:0.1.6")
}
