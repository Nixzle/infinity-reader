plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

val keystorePath: String? = System.getenv("SIGNING_KEYSTORE")

android {
    namespace = "app.infinityreader"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.infinityreader"
        minSdk = 29
        targetSdk = 36
        // CI may raise the build number to test an upgrade; the name follows the changelog.
        versionCode = (System.getenv("BUILD_NUMBER") ?: "1").toInt()
        versionName = "0.2.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("SIGNING_STORE_PASSWORD")
                keyAlias = System.getenv("SIGNING_KEY_ALIAS")
                keyPassword = System.getenv("SIGNING_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Unsigned when no key is supplied. A key is never kept in this repository.
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    lint {
        abortOnError = true
        warningsAsErrors = false
        checkDependencies = true
    }

    dependenciesInfo {
        includeInApk = false
    }

    packaging {
        resources.excludes += setOf("META-INF/*.kotlin_module", "META-INF/LICENSE*", "META-INF/NOTICE*", "DebugProbesKt.bin", "kotlin/**")
    }
}

dependencies {
    implementation(project(":core"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.navigation.compose)
    implementation(libs.coroutines.android)
    implementation(libs.coil.compose)
    implementation(libs.coil.gif)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.ui)
    implementation(libs.webkit)

    constraints {
        // Media3 asks for an older Guava. This is the first version without CVE-2026-102554.
        implementation(libs.guava)
    }

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
    debugImplementation(libs.compose.ui.test.manifest)
}

/** Writes the list of libraries that ship in the release build, in CycloneDX form. */
androidComponents.onVariants(androidComponents.selector().withBuildType("release")) { variant ->
    val ids = variant.runtimeConfiguration.incoming.resolutionResult.rootComponent.map { root ->
        val seen = sortedSetOf<String>()
        fun walk(c: org.gradle.api.artifacts.result.ResolvedComponentResult) {
            for (d in c.dependencies.filterIsInstance<org.gradle.api.artifacts.result.ResolvedDependencyResult>()) {
                val id = d.selected.id
                if (id !is org.gradle.api.artifacts.component.ModuleComponentIdentifier) walk(d.selected)
                else if (seen.add("${id.group}:${id.module}:${id.version}")) walk(d.selected)
            }
        }
        walk(root)
        seen.toList()
    }
    val out = layout.buildDirectory.file("reports/sbom.json")
    tasks.register("sbom") {
        inputs.property("ids", ids)
        outputs.file(out)
        doLast {
            val parts = ids.get().joinToString(",\n") {
                val (g, n, v) = it.split(":")
                """    {"type": "library", "group": "$g", "name": "$n", "version": "$v", "purl": "pkg:maven/$g/$n@$v"}"""
            }
            out.get().asFile.writeText("{\n  \"bomFormat\": \"CycloneDX\",\n  \"specVersion\": \"1.5\",\n  \"version\": 1,\n  \"components\": [\n$parts\n  ]\n}\n")
        }
    }
}
