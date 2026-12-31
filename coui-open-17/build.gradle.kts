import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

description = "COUI-OPEN 17"

android {
    namespace = "com.mi.couiopen17"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        minSdk = 35
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

kotlin { compilerOptions.jvmTarget.set(JvmTarget.JVM_21) }

// The library can be built without building the app. Check its own sources and
// shared code here too, including drop-in binary dependencies outside Maven.
val verifyIndependentSources = tasks.register("verifyIndependentSources") {
    group = "verification"
    val sources = listOf(project, project(":ui-foundation")).map { component ->
        component.fileTree("src/main") {
            include("**/*.kt", "**/*.java", "**/*.xml", "**/*.agsl")
        }
    }
    inputs.files(sources)
    val variants = listOf("debug", "release").associateWith { name ->
        configurations.getByName("${name}RuntimeClasspath")
    }
    doLast {
        val forbidden = Regex(
            """\b(?:io[./]github[./][\w-]+[./]coui|github\.com/[\w.-]+/coui|com[./]mi[./]oruviax)\b""",
            RegexOption.IGNORE_CASE,
        )
        inputs.files.forEach { source ->
            check(!source.useLines { rows -> rows.any(forbidden::containsMatchIn) }) {
                "Unexpected external COUI or host app reference in $source"
            }
        }
        variants.forEach { (name, classpath) ->
            classpath.incoming.resolutionResult.allComponents.forEach { component ->
                val id = component.id
                if (id is org.gradle.api.artifacts.component.ProjectComponentIdentifier) {
                    check(id.projectPath in setOf(":coui-open-17", ":ui-foundation")) {
                        "$name has an unexpected project dependency $id"
                    }
                }
                if (id is org.gradle.api.artifacts.component.ModuleComponentIdentifier) {
                    check(!id.group.split('.').any { it.equals("coui", ignoreCase = true) } &&
                        !id.module.startsWith("coui-", ignoreCase = true)) {
                        "$name contains an external COUI dependency $id"
                    }
                }
            }
            classpath.allDependencies.withType<FileCollectionDependency>().forEach { dependency ->
                check(dependency.files.none { it.name.startsWith("coui-", ignoreCase = true) }) {
                    "$name includes an external COUI binary"
                }
            }
        }
    }
}
tasks.named("preBuild") { dependsOn(verifyIndependentSources) }

dependencies {
    api(platform(libs.androidx.compose.bom))
    api(libs.androidx.compose.ui)
    api(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.lifecycle.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.dynamicanimation)
    implementation(project(":ui-foundation"))

    implementation(libs.androidx.navigation.event)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.activity.compose)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
}
