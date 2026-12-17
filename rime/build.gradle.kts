plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.typefree.rime"
    compileSdk = 36
    ndkVersion = "28.0.13004108"

    // Upstream lotem/librime-octagram relicensed to BSD-3-Clause (commit 57d18b9f);
    // commercial builds now enable the plugin by default (with user-initiated on-demand .gram download).
    val disableOctagram = project.findProperty("disableOctagram") == "true"

    defaultConfig {
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")

        ndk {
            abiFilters += listOf("arm64-v8a")
        }

        externalNativeBuild {
            cmake {
                cppFlags += listOf("-std=c++17", "-O2")
                arguments += listOf(
                    "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON",
                    "-DCMAKE_SHARED_LINKER_FLAGS=-Wl,-z,max-page-size=16384",
                    "-DTYPEFREE_ENABLE_OCTAGRAM=${if (disableOctagram) "OFF" else "ON"}"
                )
                targets("rime", "rime_jni")
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
