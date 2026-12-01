import com.android.build.api.dsl.ApplicationExtension
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies

class AndroidApplicationConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("com.android.application")
        extensions.configure<ApplicationExtension> {
            configureAndroidCommon(this)
            defaultConfig.targetSdk = libs.version("targetSdk").toInt()
            defaultConfig.testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
            buildFeatures.buildConfig = true
            buildTypes.getByName("release") {
                isMinifyEnabled = true
                isShrinkResources = true
                proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            }
            packaging.resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"

            // Store-listing values shown in Settings. They come from ~/.gradle/gradle.properties
            // (see documentation/play-store-release.md); each app's policy lives at <base>/<module name>.
            val policyBase = prop("portfolio.privacyPolicyBaseUrl").trimEnd('/')
            val policyUrl = if (policyBase.isBlank()) "" else "$policyBase/${project.name}"
            defaultConfig.buildConfigField("String", "PRIVACY_POLICY_URL", "\"$policyUrl\"")
            defaultConfig.buildConfigField("String", "CONTACT_EMAIL", "\"${prop("portfolio.contactEmail")}\"")
        }

        // A release build is only useful if Play will accept it, so stop early with a clear list
        // of what's missing. -Pportfolio.allowIncompleteRelease=true builds anyway (local testing).
        val missing = buildList {
            if (prop("release.storeFile").isBlank()) add("release.storeFile (upload keystore) and its passwords")
            if (prop("portfolio.privacyPolicyBaseUrl").isBlank()) add("portfolio.privacyPolicyBaseUrl")
            if (prop("portfolio.contactEmail").isBlank()) add("portfolio.contactEmail")
        }
        val allowIncomplete = prop("portfolio.allowIncompleteRelease") == "true"
        val checkRelease = tasks.register("checkPlayReleaseReady") {
            group = "verification"
            description = "Fails if values Play needs for this app are missing."
            doLast {
                if (missing.isNotEmpty() && !allowIncomplete) throw GradleException(
                    "Not ready for Play. Add to ~/.gradle/gradle.properties:\n" +
                        missing.joinToString("\n") { "  - $it" } +
                        "\nSee documentation/play-store-release.md, or pass -Pportfolio.allowIncompleteRelease=true for a local test build.",
                )
            }
        }
        tasks.matching { it.name == "preReleaseBuild" }.configureEach { dependsOn(checkRelease) }
        dependencies {
            add("testImplementation", libs.lib("junit"))
            add("androidTestImplementation", libs.lib("androidx-test-runner"))
            add("androidTestImplementation", libs.lib("androidx-test-ext-junit"))
        }
    }
}
