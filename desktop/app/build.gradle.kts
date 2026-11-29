import java.io.File
import java.util.Properties
import org.gradle.language.jvm.tasks.ProcessResources
import org.gradle.api.tasks.Exec
import org.gradle.api.tasks.Sync
import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose)
}

val versionFile = rootProject.file("../gradle.properties")
val levyraDesktopVersion = Properties().apply {
    versionFile.inputStream().use(::load)
}.getProperty("levyraVersionName")?.trim()
    ?: error("levyraVersionName non trovato in gradle.properties")

require(levyraDesktopVersion.matches(Regex("^[0-9]+\\.[0-9]+\\.[0-9]+([-.+][0-9A-Za-z.-]+)?$"))) {
    "Versione Levyra Desktop non valida: $levyraDesktopVersion"
}

val levyraPackageVersion = levyraDesktopVersion.substringBefore('-').substringBefore('+')
    .split('.').take(3).joinToString(".")

val generatedVersionResources = layout.buildDirectory.dir("generated/resources/desktopVersion")
val generateDesktopVersionResource = tasks.register("generateDesktopVersionResource") {
    inputs.property("levyraDesktopVersion", levyraDesktopVersion)
    outputs.dir(generatedVersionResources)
    doLast {
        val output = generatedVersionResources.get().file("levyra-desktop-version.properties").asFile
        output.parentFile.mkdirs()
        output.writeText("levyraDesktopVersion=$levyraDesktopVersion\n")
    }
}

tasks.named<ProcessResources>("processResources") {
    dependsOn(generateDesktopVersionResource)
    from(generatedVersionResources)
}

kotlin {
    sourceSets.named("main") {
        val sharedAndroidSources = objects.sourceDirectorySet(
            "sharedAndroidSources",
            "Android sources shared with Levyra Desktop"
        ).apply {
            srcDir(rootProject.file("../app/src/main/java"))
            include("com/luc4n3x/levyra/ui/i18n/**/*.kt")
            include("com/luc4n3x/levyra/ui/update/LevyraReleaseContent.kt")
            include("com/luc4n3x/levyra/ui/theme/LevyraTypeRhythm.kt")
            include("com/luc4n3x/levyra/update/AppUpdateProgress.kt")
            include("com/luc4n3x/levyra/update/ReleaseHighlights.kt")
            include("com/luc4n3x/levyra/domain/LevyraAudio.kt")
            include("com/luc4n3x/levyra/domain/SouthAsianMusic.kt")
            include("com/luc4n3x/levyra/ui/HomeSoundtrackPortraits.kt")
            include("com/luc4n3x/levyra/domain/ParametricEqualizer.kt")
            include("com/luc4n3x/levyra/domain/OrbitEqualizer.kt")
            include("com/luc4n3x/levyra/domain/PlaylistImportFailureKind.kt")
            include("com/luc4n3x/levyra/domain/DownloadQualityChoice.kt")
            include("com/luc4n3x/levyra/domain/NightListening.kt")
            include("com/luc4n3x/levyra/domain/SmartAudioProfiles.kt")
            include("com/luc4n3x/levyra/domain/SmartResume.kt")
            include("com/luc4n3x/levyra/domain/AdaptiveListening.kt")
            include("com/luc4n3x/levyra/domain/LyricsProviderPriority.kt")
            include("com/luc4n3x/levyra/data/YoutubeAvatarFallbackInterceptor.kt")
            include("com/luc4n3x/levyra/data/editorial/EditorialPicks.kt")
            include("com/luc4n3x/levyra/feature/radio/RadioCategory.kt")
            include("com/luc4n3x/levyra/feature/radio/RadioFavoriteSort.kt")
            include("com/luc4n3x/levyra/domain/Models.kt")
            include("com/luc4n3x/levyra/domain/ArtistIdentity.kt")
            include("com/luc4n3x/levyra/domain/PlaybackManifest.kt")
            include("com/luc4n3x/levyra/domain/VideoQuality.kt")
            include("com/luc4n3x/levyra/domain/LevyraContentLocales.kt")
            include("com/luc4n3x/levyra/domain/LevyraMusicRegion.kt")
            include("com/luc4n3x/levyra/domain/SmartOffline.kt")
            include("com/luc4n3x/levyra/domain/PlaylistOrganization.kt")
            include("com/luc4n3x/levyra/domain/PlaylistAlbums.kt")
            include("com/luc4n3x/levyra/viewmodel/PlaybackTitleKey.kt")
            include("com/luc4n3x/levyra/feature/discovery/BubbleOrbit.kt")
            include("com/luc4n3x/levyra/feature/discovery/DiscoveryModels.kt")
            include("com/luc4n3x/levyra/feature/discovery/DiscoveryDeck.kt")
            include("com/luc4n3x/levyra/feature/discovery/DiscoveryEngine.kt")
            include("com/luc4n3x/levyra/feature/discovery/DiscoveryRanker.kt")
            include("com/luc4n3x/levyra/feature/discovery/DiscoveryFilmScores.kt")
            include("com/luc4n3x/levyra/feature/discovery/DiscoveryInteractionCodec.kt")
            include("com/luc4n3x/levyra/feature/discovery/MusicBrainzScout.kt")
            include("com/luc4n3x/levyra/data/lore/ArtistLoreRepository.kt")
            include("com/luc4n3x/levyra/data/ArtistBiographyRules.kt")
            include("com/luc4n3x/levyra/data/apple/AppleArtistPage.kt")
            include("com/luc4n3x/levyra/data/apple/AppleDeveloperTokenProvider.kt")
            include("com/luc4n3x/levyra/data/apple/AppleExploreCatalog.kt")
            include("com/luc4n3x/levyra/data/apple/AppleMatchScoring.kt")
            include("com/luc4n3x/levyra/data/apple/AppleMusicCatalogPage.kt")
            include("com/luc4n3x/levyra/data/apple/AppleMusicEditorialRepository.kt")
            include("com/luc4n3x/levyra/data/apple/AppleMusicHomeShelves.kt")
            include("com/luc4n3x/levyra/data/apple/AppleTitleMatcher.kt")
            include("com/luc4n3x/levyra/data/apple/AppleTrackMetadata.kt")
            include("com/luc4n3x/levyra/data/apple/AppleSongDetails.kt")
            include("com/luc4n3x/levyra/data/local/ArtistLoreEntity.kt")
            exclude("com/luc4n3x/levyra/ui/i18n/LevyraPersonalizedSearchStrings.kt")
            exclude("com/luc4n3x/levyra/ui/i18n/LevyraPersonalCollectionStrings.kt")
            exclude("com/luc4n3x/levyra/ui/i18n/LevyraSmartOfflineCount.kt")
            exclude("com/luc4n3x/levyra/ui/i18n/LevyraRadioLibraryStrings.kt")
            exclude("com/luc4n3x/levyra/ui/i18n/LevyraHomeCompositionStrings.kt")
            exclude("com/luc4n3x/levyra/ui/i18n/LevyraMoodStyleStrings.kt")
            exclude("com/luc4n3x/levyra/ui/i18n/LevyraFreshDiscoveryStrings.kt")
        }
        kotlin.source(sharedAndroidSources)
    }
}

fun runBuildTool(vararg command: String) {
    val process = ProcessBuilder(*command).inheritIO().start()
    check(process.waitFor() == 0) { "${command.firstOrNull()} exited with ${process.exitValue()}" }
}

val generatedComposeResources = layout.buildDirectory.dir("generated/composeResources/main")
val prepareComposeResources = tasks.register<Sync>("prepareComposeResources") {
    from(layout.projectDirectory.file("src/main/resources/icons/levyra.png"))
    from(layout.projectDirectory.file("src/main/resources/icons/levyra_mark.png"))
    from(layout.projectDirectory.file("../../app/src/main/res/drawable/levyra_logo.png"))
    from(layout.projectDirectory.file("../../app/src/main/res/drawable-nodpi/onboarding_levyra_brand.webp"))
    into(generatedComposeResources.map { it.dir("drawable") })
}

val isMac = providers.provider { System.getProperty("os.name").orEmpty().startsWith("Mac", true) }
val macArch = providers.provider {
    when (System.getProperty("os.arch").orEmpty().lowercase()) {
        "aarch64", "arm64" -> "arm64"
        else -> "x86_64"
    }
}
val macNativeDirectory = layout.buildDirectory.dir("native/macos")
val macNowPlayingLibrary = macNativeDirectory.map { it.file("libLevyraNowPlaying.dylib") }
val compileMacNowPlaying = tasks.register<Exec>("compileMacNowPlaying") {
    onlyIf { isMac.get() }
    inputs.file(layout.projectDirectory.file("../packaging/macos/LevyraNowPlaying.swift"))
    outputs.file(macNowPlayingLibrary)
    doFirst {
        val target = "${macArch.get()}-apple-macosx12.0"
        commandLine(
            "xcrun", "swiftc", "-O", "-swift-version", "5", "-parse-as-library",
            "-emit-library", "-module-name", "LevyraNowPlaying",
            "-target", target,
            "-framework", "MediaPlayer",
            "-framework", "AppKit",
            "-framework", "CoreAudio",
            layout.projectDirectory.file("../packaging/macos/LevyraNowPlaying.swift").asFile.absolutePath,
            "-o", macNowPlayingLibrary.get().asFile.absolutePath
        )
    }
}

val vlcAppDirectory = providers.provider<File> {
    val configured = System.getenv("LEVYRA_VLC_APP").orEmpty()
    val app = configured.ifBlank { "/Applications/VLC.app" }
    File(app, "Contents/MacOS")
}
val stagedAppResources = layout.buildDirectory.dir("compose/appResources")
val stageDesktopAppResources = tasks.register<Sync>("stageDesktopAppResources") {
    from(layout.projectDirectory.dir("resources"))
    from(compileMacNowPlaying) { into("vlc/native") }
    from(vlcAppDirectory.map { File(it, "lib") }) { into("vlc/lib") }
    from(vlcAppDirectory.map { File(it, "plugins") }) {
        into("vlc/plugins")
        exclude("libmacosx_plugin.dylib")
    }
    from(vlcAppDirectory.map { File(it, "share") }) { into("vlc/share") }
    from(layout.projectDirectory.file("../packaging/macos/VLC-NOTICE.txt")) { into("vlc") }
    from(layout.projectDirectory.file("../packaging/macos/VLC-COPYING")) { into("vlc") }
    from(layout.projectDirectory.file("../packaging/macos/VLC-COPYING.LIB")) { into("vlc") }
    into(stagedAppResources)
    doLast {
        if (!isMac.get()) return@doLast
        val vlc = stagedAppResources.get().dir("vlc/lib").asFile
        val libvlc = File(vlc, "libvlc.dylib")
        val libvlccore = File(vlc, "libvlccore.dylib")
        if (libvlccore.isFile) {
            runBuildTool("install_name_tool", "-id", "@loader_path/libvlccore.dylib", libvlccore.absolutePath)
        }
        if (libvlc.isFile) {
            runBuildTool("install_name_tool", "-id", "@loader_path/libvlc.dylib", libvlc.absolutePath)
            runBuildTool(
                "install_name_tool", "-change", "@rpath/libvlccore.dylib",
                "@loader_path/libvlccore.dylib", libvlc.absolutePath
            )
        }
        val nativeBridge = File(vlc.parentFile, "native/libLevyraNowPlaying.dylib")
        if (nativeBridge.isFile) {
            runBuildTool(
                "install_name_tool", "-id", "@rpath/libLevyraNowPlaying.dylib",
                nativeBridge.absolutePath
            )
        }
        listOf(libvlc, libvlccore, nativeBridge).filter { it.isFile }.forEach { library ->
            runBuildTool("codesign", "--force", "--sign", "-", library.absolutePath)
        }
        val pluginsDirectory = File(vlc.parentFile, "plugins")
        if (pluginsDirectory.isDirectory) {
            pluginsDirectory.walkTopDown().filter { it.isFile && it.extension == "dylib" }.forEach { plugin ->
                runBuildTool(
                    "install_name_tool", "-change", "@rpath/libvlccore.dylib",
                    "@loader_path/../lib/libvlccore.dylib", plugin.absolutePath
                )
                runBuildTool("codesign", "--force", "--sign", "-", plugin.absolutePath)
            }
        }
    }
}

dependencies {
    implementation(project(":core"))
    implementation(project(":player"))

    implementation(compose.desktop.currentOs)
    implementation(libs.compose.material3)
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui)
    implementation(libs.compose.resources)

    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.json)
    implementation(libs.okhttp)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.okio)
    implementation(libs.jna)
    implementation(libs.jna.platform)
    implementation(libs.dbus.core)
    runtimeOnly(libs.dbus.unixsocket)

    implementation(libs.slf4j.api)
    compileOnly(libs.room.common)

    runtimeOnly(libs.slf4j.simple)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}

compose.resources {
    publicResClass = true
    packageOfResClass = "com.luc4n3x.levyra.desktop.app.generated.resources"
    customDirectory("main", prepareComposeResources.map { generatedComposeResources.get() })
}

compose.desktop {
    application {
        mainClass = "com.luc4n3x.levyra.desktop.app.MainKt"
        if (isMac.get()) {
            jvmArgs("-Dskiko.renderApi=METAL")
        }

        buildTypes.release.proguard {
            isEnabled.set(isMac.get())
            obfuscate.set(false)
            optimize.set(false)
            configurationFiles.from(project.file("proguard-rules.pro"))
        }

        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe, TargetFormat.Deb, TargetFormat.Rpm, TargetFormat.Dmg)
            packageName = "Levyra"
            packageVersion = levyraPackageVersion
            description = "Levyra Desktop"
            copyright = if (isMac.get()) "Copyright (c) LUC4N3X. macOS app by Marco Cebrián Muiño." else "Copyright (c) LUC4N3X"
            vendor = "LUC4N3X"
            licenseFile.set(rootProject.file("packaging/windows/TERMS.txt"))
            includeAllModules = true
            appResourcesRootDir.set(project.layout.projectDirectory.dir("resources"))

            linux {
                iconFile.set(layout.projectDirectory.file("src/main/resources/icons/levyra.png"))
                packageName = "levyra"
                shortcut = true
                menuGroup = "AudioVideo"
                appCategory = "AudioVideo"
                debMaintainer = "LUC4N3X"
                rpmLicenseType = "GPL-3.0-only"
            }

            windows {
                iconFile.set(rootProject.file("packaging/windows/levyra.ico"))
                menu = true
                menuGroup = "Levyra"
                shortcut = true
                dirChooser = true
                perUserInstall = true
                upgradeUuid = "0f3f2d8c-2f1e-4a7b-9a51-6d9c2a1f5b74"
            }

            macOS {
                iconFile.set(rootProject.file("packaging/macos/levyra.icns"))
                bundleID = "com.luc4n3x.levyra"
                dockName = "Levyra"
                appCategory = "public.app-category.music"
                minimumSystemVersion = "12.0"
                infoPlist {
                    extraKeysRawXml = """
                        <key>CFBundleURLTypes</key>
                        <array>
                            <dict>
                                <key>CFBundleURLName</key>
                                <string>Levyra URL</string>
                                <key>CFBundleURLSchemes</key>
                                <array>
                                    <string>levyra</string>
                                </array>
                            </dict>
                        </array>
                        <key>NSHighResolutionCapable</key>
                        <true/>
                        <key>NSSupportsAutomaticGraphicsSwitching</key>
                        <true/>
                    """.trimIndent()
                }
                signing {
                    val identity = providers.environmentVariable("LEVYRA_MAC_SIGN_IDENTITY")
                    sign.set(identity.isPresent)
                    identity.orNull?.let { this.identity.set(it) }
                }
            }
        }
    }
}

tasks.matching {
    it.name == "packageReleaseDistributionForCurrentOS" || it.name == "packageReleaseDmg" ||
        it.name == "createReleaseDistributable" || it.name == "packageDmg"
}.configureEach {
    dependsOn(stageDesktopAppResources)
}

tasks.matching { it.name == "prepareAppResources" }.configureEach {
    if (this is Sync) {
        dependsOn(stageDesktopAppResources)
        (this as Sync).from(stagedAppResources)
    }
}

tasks.matching { it.name in setOf("run", "runDistributable", "runRelease", "runReleaseDistributable") }.configureEach {
    dependsOn(stageDesktopAppResources)
}

val macDmgCredits = layout.projectDirectory.file("../packaging/macos/Credits.txt")
tasks.matching { it.name == "packageReleaseDmg" }.configureEach {
    inputs.file(macDmgCredits)
    doLast {
        if (!isMac.get()) return@doLast
        val dmgDirectory = layout.buildDirectory.dir("compose/binaries/main-release/dmg").get().asFile
        val dmg = dmgDirectory.listFiles { file -> file.extension == "dmg" }?.singleOrNull() ?: return@doLast
        val writable = File(temporaryDir, "writable.dmg")
        val mountPoint = File(temporaryDir, "volume")
        writable.delete()
        mountPoint.deleteRecursively()
        mountPoint.mkdirs()
        runBuildTool("hdiutil", "convert", dmg.absolutePath, "-format", "UDRW", "-o", writable.absolutePath)
        runBuildTool("hdiutil", "attach", writable.absolutePath, "-nobrowse", "-noautoopen", "-mountpoint", mountPoint.absolutePath)
        try {
            macDmgCredits.asFile.copyTo(File(mountPoint, "Credits.txt"), overwrite = true)
        } finally {
            runBuildTool("hdiutil", "detach", mountPoint.absolutePath)
        }
        dmg.delete()
        val output = File(dmgDirectory, "Levyra-$levyraDesktopVersion.dmg")
        output.delete()
        runBuildTool("hdiutil", "convert", writable.absolutePath, "-format", "UDZO", "-imagekey", "zlib-level=9", "-o", output.absolutePath)
        writable.delete()
    }
}

tasks.matching { it.name == "packageReleaseDistributionForCurrentOS" }.configureEach {
    if (isMac.get() && providers.environmentVariable("LEVYRA_MAC_SIGN_IDENTITY").isPresent.not()) {
        doLast {
            val app = layout.buildDirectory.dir("compose/binaries/main-release/app").get().asFile
            if (app.isDirectory) {
                runBuildTool("codesign", "--force", "--deep", "--sign", "-", app.absolutePath)
            }
        }
    }
}
