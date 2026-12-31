/*
 * Super Wallpapers for Samsung - brings Xiaomi's and Meizu's super wallpapers to Samsung Galaxy phones
 * Copyright (C) 2026 Hüseyin Yamakoğlu <huseyin@yamakoglu.com>
 *
 * This file is part of Super Wallpapers for Samsung.
 *
 * Super Wallpapers for Samsung is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * Super Wallpapers for Samsung is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Super Wallpapers for Samsung.  If not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */

import java.util.Properties
import javax.inject.Inject
import javax.tools.ToolProvider

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val r8 = configurations.create("r8")

dependencies {
    implementation(project(":converter"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.xposed.service) // tells whether Vector has our module enabled
    compileOnly(libs.xposed) // provided by Vector on rooted phones
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.junit)
    testImplementation(libs.xposed)
    testImplementation(libs.apksig) // signs a wallpaper to install
    testImplementation(libs.r8) // makes DEX files to read
    r8(libs.r8)
}

// Your own signing key: create keystore.properties with storeFile, storePassword, keyAlias and keyPassword.
val keystore = rootProject.file("keystore.properties").takeIf { it.exists() }
    ?.let { file -> Properties().apply { file.inputStream().use(::load) } }

// Every digit of the version has one place: 1.0.9 is followed by 1.1.0.
val version = "1.0.0"

android {
    namespace = "io.github.samsungsuperwallpapers"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    ndkVersion = "30.0.16248370"

    defaultConfig {
        applicationId = "io.github.huseyinymk.superwallpapers"
        minSdk = 30
        targetSdk = 36
        versionCode = version.replace(".", "").toInt() // 1.4.6 becomes 146
        versionName = version
    }

    signingConfigs {
        if (keystore != null) create("release") {
            storeFile = rootProject.file(keystore.getProperty("storeFile"))
            storePassword = keystore.getProperty("storePassword")
            keyAlias = keystore.getProperty("keyAlias")
            keyPassword = keystore.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName(if (keystore != null) "release" else "debug")
        }
    }

    buildFeatures.compose = true
    testOptions.unitTests {
        isIncludeAndroidResources = true
        all { it.inputs.files(rootProject.files("README.md", "CHANGELOG.md", "PRIVACY.md"), rootProject.fileTree("docs/i18n")) } // for ReadmeTest
    }
    sourceSets.getByName("test").java.directories += "../shim/src/main/java/io" // to test the shim
    androidResources.localeFilters += listOf(
        "ar", "az", "bn", "de", "el", "en", "es", "fa", "fr", "hi", "in", "it", "iw", "ja", "ko", "mr", "nl", "pl", "pt", "ru", "sv", "ta", "te",
        "th", "tr", "ur", "vi", "zh-rCN", "zh-rTW",
    )
    packaging.resources.excludes += "/META-INF/{LICENSE*,NOTICE*,DEPENDENCIES}"

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

/**
 * Compiles the `shim` sources to `assets/shim.dex` and `assets/libSSW.so`, which the converter adds to the wallpapers,
 * and puts the licences next to them, because they have to go with every copy of the app.
 */
abstract class BuildShim : DefaultTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val sources: ConfigurableFileCollection
    @get:InputFiles @get:PathSensitive(PathSensitivity.NAME_ONLY) abstract val licences: ConfigurableFileCollection
    @get:Classpath abstract val androidJar: ListProperty<RegularFile>
    @get:Classpath abstract val d8: ConfigurableFileCollection
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val library: RegularFileProperty
    @get:Internal abstract val ndk: DirectoryProperty
    @get:Input abstract val ndkVersion: Property<String>
    @get:OutputDirectory abstract val assets: DirectoryProperty
    @get:Inject abstract val exec: ExecOperations

    @TaskAction fun build() {
        val jar = androidJar.get().first().asFile.path
        val classes = temporaryDir.resolve("classes").apply { deleteRecursively(); mkdirs() }
        val options = listOf("--release", "11", "-nowarn", "-cp", jar, "-d", classes.path)
        val exit = ToolProvider.getSystemJavaCompiler()
            .run(null, null, null, *(options + sources.files.map { it.path }).toTypedArray())
        check(exit == 0) { "The shim does not compile" }

        val dex = temporaryDir.resolve("dex").apply { deleteRecursively(); mkdirs() }
        exec.javaexec {
            classpath = d8
            mainClass = "com.android.tools.r8.D8"
            args("--release", "--min-api", "30", "--lib", jar, "--output", dex.path)
            args(classes.walk().filter { it.extension == "class" }.map { it.path }.toList())
        }
        dex.resolve("classes.dex").copyTo(assets.get().asFile.resolve("shim.dex"), overwrite = true)

        val compiler = ndk.get().dir("toolchains/llvm/prebuilt").asFile.listFiles()!!.single().resolve("bin")
            .run { resolve("clang.exe").takeIf { it.exists() } ?: resolve("clang") }
        exec.exec {
            commandLine(
                compiler.path, "--target=aarch64-linux-android30", "-shared", "-Os", "-s", "-Wall", "-Werror", "-fvisibility=hidden",
                "-Wl,-z,max-page-size=16384", "-Wl,-soname,libSSW.so", "-o", assets.get().file("libSSW.so").asFile.path,
                library.get().asFile.path, "-lEGL",
            )
        }
        licences.forEach { it.copyTo(assets.get().asFile.resolve(it.name), overwrite = true) }
    }
}

androidComponents {
    val buildShim = tasks.register<BuildShim>("buildShim") {
        sources.from(rootProject.fileTree("shim") { include("**/*.java") })
        licences.from(rootProject.files("LICENSE", "THIRD-PARTY-NOTICES.md", "licenses/Apache-2.0.txt"))
        androidJar = sdkComponents.bootClasspath
        d8.from(r8)
        library = rootProject.file("shim/src/main/c/swap.c")
        ndk = sdkComponents.ndkDirectory
        ndkVersion = android.ndkVersion
    }
    onVariants { it.sources.assets?.addGeneratedSourceDirectory(buildShim, BuildShim::assets) }
}
