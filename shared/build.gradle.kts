import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.serialization)
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.sql)
}

kotlin {
    listOf(
        iosArm64(),
        iosSimulatorArm64(),
    ).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "Shared"
            isStatic = true
        }
    }
    android {
        namespace = "com.example.shedule_viewer.shared"
        compileSdk {
            version =
                release(
                    libs.versions.android.compileSdk
                        .get()
                        .toInt(),
                ) {
                    minorApiLevel =
                        libs.versions.android.compileSdkMinor
                            .get()
                            .toInt()
                }
        }
        minSdk =
            libs.versions.android.minSdk
                .get()
                .toInt()
        compilerOptions {
            jvmTarget = JvmTarget.JVM_11
        }
        withHostTest {}
    }
    sourceSets {
        androidMain.dependencies {
            api(libs.ktorclientokhttp)
            implementation(libs.androiddriver)
        }
        commonMain.dependencies {
            api(libs.ktorclientcore)
            api(libs.kotlinxdatetime)
            api(libs.kotlinxcoroutinescore)
            implementation(libs.kotlinxserializationjson)
            api(libs.runtime)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinxcoroutinestest)
            implementation(libs.ktorclientmock)
        }
    }
}

sqldelight {
    databases {
        create("PlannerDb") { packageName.set("com.example.shedule_viewer") }
    }
}
