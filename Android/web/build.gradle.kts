plugins { kotlin("multiplatform"); kotlin("plugin.serialization") }
kotlin {
    js {
        nodejs()
        useEsModules()
        binaries.executable()
        compilerOptions { target = "es2015"; optIn.add("kotlin.js.ExperimentalJsExport") }
    }
    sourceSets.jsMain {
        // Exact motorul de pe Android; ce lipsește din Java e în src/jsMain/kotlin/java.
        kotlin.srcDir("../core/src/main/kotlin")
        dependencies {
            implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
        }
    }
}
