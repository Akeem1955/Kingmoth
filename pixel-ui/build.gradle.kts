import java.io.File
import javax.imageio.ImageIO

plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.kingmoth.pixelui"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    defaultConfig {
        minSdk = 26
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    api(project(":core"))
}

/**
 * Fails the build when art breaks the 64-color screen budget (Requirement 8.1): every Arena and every Fighter's
 * files together must stay within their share, so any Arena with any two Fighters plus the HUD fits.
 */
val checkPalette =
    tasks.register("checkPalette") {
        val assets = layout.projectDirectory.dir("src/main/assets")
        inputs.dir(assets)
        doLast {
            val arenaBudget = 20
            val fighterBudget = 20

            fun colors(files: List<File>): Int =
                files
                    .flatMap { file ->
                        val image = ImageIO.read(file)
                        (0 until image.height).flatMap { y ->
                            (0 until image.width).map { x -> image.getRGB(x, y) }.filter { it ushr 24 == 0xFF }
                        }
                    }.toSet()
                    .size
            val problems = mutableListOf<String>()
            assets.dir("arenas").asFile.listFiles { f -> f.extension == "png" }.orEmpty().forEach { arena ->
                colors(listOf(arena)).let {
                    if (it >
                        arenaBudget
                    ) {
                        problems += "${arena.name}: $it colors > $arenaBudget"
                    }
                }
            }
            assets.dir("fighters").asFile.listFiles { f -> f.isDirectory }.orEmpty().forEach { dir ->
                val n = colors(dir.listFiles { f -> f.extension == "png" }.orEmpty().toList())
                if (n > fighterBudget) problems += "fighters/${dir.name}: $n colors > $fighterBudget"
            }
            check(problems.isEmpty()) { "Palette budget exceeded:\n" + problems.joinToString("\n") }
        }
    }

tasks.named("preBuild") { dependsOn(checkPalette) }
