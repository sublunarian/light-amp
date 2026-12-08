pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        // The LP3 keyboard and the Tool Manager library, which the SDK pulls from
        // JitPack; no credentials needed. Light's groups only: anyone can publish
        // to JitPack, so it is never a fallback.
        maven {
            name = "JitPack"
            url = uri("https://jitpack.io")
            content {
                includeGroup("com.github.lightphone")
                includeGroup("com.github.lightphone.light-tool-manager")
            }
        }
    }
    versionCatalogs {
        create("libs") {
            from(files("light-sdk/gradle/libs.versions.toml"))
        }
    }
}

rootProject.name = "light-amp"

// Light's SDK is the `light-sdk` submodule, used exactly as Light publishes it.
val sdkDir = file("light-sdk")
if (!File(sdkDir, "sdk").exists()) {
    error("The light-sdk submodule is empty. Run: git submodule update --init")
}

includeBuild("light-sdk/plugin")

include(":lint-rules")
project(":lint-rules").projectDir = file("light-sdk/lint-rules")

include(":sdk:shared")
project(":sdk").projectDir = file("light-sdk/sdk")
project(":sdk:shared").projectDir = file("light-sdk/sdk/shared")

include(":sdk:ui")
project(":sdk:ui").projectDir = file("light-sdk/sdk/ui")

include(":sdk:client")
project(":sdk:client").projectDir = file("light-sdk/sdk/client")

include(":sdk:digest")
project(":sdk:digest").projectDir = file("light-sdk/sdk/digest")

include(":sdk:trust")
project(":sdk:trust").projectDir = file("light-sdk/sdk/trust")

include(":sdk:trust-apksig")
project(":sdk:trust-apksig").projectDir = file("light-sdk/sdk/trust-apksig")

include(":sdk:trust-android-validation")
project(":sdk:trust-android-validation").projectDir = file("light-sdk/sdk/trust-android-validation")

include(":sdk:server")
project(":sdk:server").projectDir = file("light-sdk/sdk/server")

include(":sdk:emulator")
project(":sdk:emulator").projectDir = file("light-sdk/sdk/emulator")

include(":tool")
