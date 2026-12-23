package gov.anzong.androidnga

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ReleaseWorkflowContractTest {
    private val repositoryRoot = generateSequence(File(requireNotNull(System.getProperty("user.dir")))) { it.parentFile }
        .first { File(it, ".github/workflows/build.yml").isFile }

    @Test
    fun releaseBuildKeepsProductionIdentityAndNoPreviewVariantExists() {
        val gradle = File(repositoryRoot, "nga_phone_base_3.0/build.gradle").readText()
        val release = buildTypeBlock(gradle, "release")
        val debug = buildTypeBlock(gradle, "debug")

        assertTrue(gradle.contains("applicationId \"com.github.tophtab.ngajustworks\""))
        assertTrue(debug.contains("applicationIdSuffix '.debug'"))
        assertFalse(gradle.contains("        preview {"))
        assertFalse(gradle.contains("assemblePreview"))

        assertTrue(release.contains("debuggable false"))
        assertTrue(release.contains("jniDebuggable false"))
        assertFalse("AGP 9 removed RenderScript build type configuration", release.contains("renderscriptDebuggable"))
        assertTrue(release.contains("minifyEnabled true"))
        assertTrue(release.contains("signingConfig signingConfigs.release"))
    }

    @Test
    fun roomConsumerRulesPreserveReflectiveDatabaseConstruction() {
        val accountGradle = File(repositoryRoot, "lib_bu_account/build.gradle").readText()
        assertTrue(accountGradle.contains("consumerProguardFiles \"consumer-rules.pro\""))
        val rules = File(repositoryRoot, "lib_bu_account/consumer-rules.pro").readLines()
            .map { it.substringBefore('#') }.joinToString("\n")
        assertTrue(
            "Room uses Class.newInstance: class-only keep must also preserve public no-arg constructors",
            Regex("-keep\\s+class\\s+\\*\\s+extends\\s+androidx\\.room\\.RoomDatabase\\s*\\{\\s*public\\s+<init>\\(\\);\\s*}")
                .containsMatchIn(rules),
        )
    }

    @Test
    fun routerRegistersServicesExplicitlyWithoutReflectionOrArouter() {
        val registry = File(
            repositoryRoot,
            "nga_phone_base_3.0/src/main/java/gov/anzong/androidnga/arouter/AppRouterRegistry.kt",
        ).readText()
        assertTrue(registry.contains("ServiceRegistry.register<IThemeManagerService>(ThemeManagerService())"))
        assertTrue(registry.contains("ServiceRegistry.register<IUserManagerService>(UserManagerService())"))
        val rules = File(repositoryRoot, "nga_phone_base_3.0/proguard.cfg").readText()
        assertFalse("ARouter ProGuard rules should be removed once AppRouter replaces ARouter", rules.contains("com.alibaba.android.arouter"))
    }

    @Test
    fun retrofitConsumerRulesPreserveReturnTypeGenericSignatures() {
        val gradle = File(repositoryRoot, "lib_base_network/build.gradle").readText()
        assertTrue(gradle.contains("consumerProguardFiles \"consumer-rules.pro\""))
        val rules = File(repositoryRoot, "lib_base_network/consumer-rules.pro").readLines()
            .map { it.substringBefore('#').trim() }.filter { it.isNotEmpty() }.joinToString("\n")
        assertTrue(
            "Retrofit's official R8 full-mode return-type rule must accompany the legacy adapter",
            rules.contains("-if interface * { @retrofit2.http.* public *** *(...); }\n" +
                "-keep,allowoptimization,allowshrinking,allowobfuscation class <3>"),
        )
    }

    @Test
    fun checkoutUsesShallowTagWithBloblessPartialClone() {
        val workflow = File(repositoryRoot, ".github/workflows/build.yml").readText()
        val checkout = stepBody(workflow, "Checkout project sources", "Derive release identity")

        assertEquals(1, Regex("(?m)^\\s*uses: actions/checkout@v4\\s*$").findAll(checkout).count())
        assertEquals(1, Regex("(?m)^\\s*fetch-depth: 1\\s*$").findAll(checkout).count())
        assertEquals(1, Regex("(?m)^\\s*filter: blob:none\\s*$").findAll(checkout).count())
    }

    @Test
    fun installAndTargetSdkStayPinnedWhileCompileSdkMeetsMiuixRequirements() {
        val rootGradle = File(repositoryRoot, "build.gradle").readText()
        val appGradle = File(repositoryRoot, "nga_phone_base_3.0/build.gradle").readText()

        assertTrue(rootGradle.contains("minSdkVersion = 29"))
        assertTrue(rootGradle.contains("targetSdkVersion = 36"))
        assertTrue(rootGradle.contains("compileSdkVersion = 37"))
        assertTrue(rootGradle.contains("compileSdkMinor = 2"))
        assertTrue(appGradle.contains("minSdkVersion project.minSdkVersion"))
        assertTrue(appGradle.contains("targetSdkVersion project.targetSdkVersion"))
        assertTrue(appGradle.contains("compileSdk project.compileSdkVersion"))
        assertTrue(appGradle.contains("compileSdkMinor project.compileSdkMinor"))
        assertTrue(appGradle.contains("abiFilters 'arm64-v8a'"))
        val androidModuleGradles = requireNotNull(repositoryRoot.listFiles())
            .map { File(it, "build.gradle") }
            .filter { it.isFile && it.readText().contains("com.android.") }
        assertTrue(androidModuleGradles.isNotEmpty())
        androidModuleGradles.forEach { moduleGradle ->
            assertTrue(
                "${moduleGradle.parentFile?.name ?: moduleGradle.path} must inherit the shared minSdk",
                Regex("minSdk(?:Version)?\\s+project\\.minSdkVersion")
                    .containsMatchIn(moduleGradle.readText()),
            )
        }
    }

    private fun stepBody(workflow: String, name: String, nextName: String): String {
        val marker = "      - name: $name"
        val start = workflow.indexOf(marker)
        require(start >= 0) { "Missing workflow step: $name" }
        val end = workflow.indexOf("      - name: $nextName", start)
        require(end > start) { "Missing workflow step after $name: $nextName" }
        return workflow.substring(start, end)
    }

    private fun buildTypeBlock(gradle: String, name: String): String {
        val header = "$name {"
        val buildTypesStart = gradle.indexOf("buildTypes {")
        require(buildTypesStart >= 0) { "Missing buildTypes block" }
        val start = gradle.indexOf(header, buildTypesStart)
        require(start >= 0) { "Missing $name build type" }
        val openingBrace = gradle.indexOf('{', start)
        var depth = 0
        for (index in openingBrace until gradle.length) {
            when (gradle[index]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return gradle.substring(start, index + 1)
                }
            }
        }
        error("Unclosed $name build type")
    }
}
