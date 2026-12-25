import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.compose.desktop.application.tasks.AbstractJPackageTask
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.io.ByteArrayOutputStream
import java.net.URI
import java.security.MessageDigest

plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

dependencies {
    implementation(project(":shared"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(libs.koin.core)
    implementation(libs.okio)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.kotlinx.serialization.json)
}

// ---- libmpv for Windows ----
// Linux distributions package libmpv, so the .deb and .rpm depend on it. Windows has no such thing: mpv's own LGPL build is packed
// with the app. It is pinned by version and checksum.
val mpvVersion = "0.42.0"
val mpvSha256 = "8e5f77430efc53ef175804ba6618527e3af0448a0dcabf04d3cc72659d1a6fce"
val nativeResources = layout.buildDirectory.dir("nativeResources")

val fetchWindowsMpv by tasks.registering {
    description = "Downloads the libmpv DLL that is packed with the Windows app."
    val url = "https://github.com/mpv-player/mpv/releases/download/v$mpvVersion/libmpv-v$mpvVersion-x86_64-w64-mingw32-lgpl.zip"
    val sha = mpvSha256
    val zip = layout.buildDirectory.file("downloads/libmpv-$mpvVersion.zip")
    val out = nativeResources.map { it.dir("windows-x64") }
    val archives = project.objects.newInstance<Archives>()
    inputs.property("sha", sha)
    outputs.dir(out)
    doLast {
        val file = zip.get().asFile
        fun digest() = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }
        if (!file.isFile || digest() != sha) {
            file.parentFile.mkdirs()
            URI(url).toURL().openStream().use { input -> file.outputStream().use { input.copyTo(it) } }
            val got = digest()
            if (got != sha) { file.delete(); throw GradleException("libmpv download has checksum $got, expected $sha") }
        }
        archives.files.copy {
            from(archives.archives.zipTree(file)) { include("libmpv-2.dll", "LICENSE.LGPL") }
            into(out)
        }
    }
}

interface Archives {
    @get:Inject val archives: ArchiveOperations
    @get:Inject val files: FileSystemOperations
    @get:Inject val exec: ExecOperations
}

if (System.getProperty("os.name").startsWith("Windows")) {
    tasks.matching { it.name == "prepareAppResources" }.configureEach { dependsOn(fetchWindowsMpv) }
}

compose.desktop {
    application {
        mainClass = "app.thraize.yume.desktop.MainKt"
        // For development: -Pyume.home=<folder> keeps test data away from the real library, -Pyume.libmpv=<file> picks a libmpv.
        listOf("yume.home", "yume.libmpv").forEach { key -> providers.gradleProperty(key).orNull?.let { jvmArgs("-D$key=$it") } }
        jvmArgs("-Xmx1g")

        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe, TargetFormat.Deb, TargetFormat.Rpm)
            packageName = "Yume"
            packageVersion = "0.1.0"
            description = "Anime catalogue and player"
            vendor = "Yume"
            licenseFile.set(rootProject.file("LICENSE"))
            appResourcesRootDir.set(nativeResources)
            modules("java.instrument", "java.management", "java.naming", "jdk.unsupported")

            windows {
                iconFile.set(file("icons/yume.ico"))
                menuGroup = "Yume"
                shortcut = true
                perUserInstall = true
                dirChooser = true
                // Never change this: it is how an installer recognises the version it replaces.
                upgradeUuid = "7f0a4e0e-3f0b-4d53-9c55-2f1f5b8f6a4d"
            }
            linux {
                iconFile.set(file("icons/yume.png"))
                packageName = "yume"
                shortcut = true
                menuGroup = "AudioVideo"
                appCategory = "video"
                debMaintainer = "7HR4IZ3@users.noreply.github.com"
                rpmLicenseType = "MIT"
            }
        }
    }
}

// jpackage only finds the system libraries an app needs when it runs on the same kind of system as the package is for, so they are
// listed here: libmpv, what Java's windows and the drawing library link to, and notify-send. No spaces: each word would become an
// argument of its own.
val debPackages = listOf(
    "libmpv2|libmpv1", "libx11-6", "libxext6", "libxi6", "libxrender1", "libxtst6", "libgl1", "libfontconfig1",
    "libasound2t64|libasound2", "libnotify-bin",
)
val rpmPackages = listOf(
    "mpv-libs", "libX11", "libXext", "libXi", "libXrender", "libXtst", "libglvnd-glx", "fontconfig", "alsa-lib", "libnotify",
)

tasks.withType<AbstractJPackageTask>().configureEach {
    when (targetFormat) {
        TargetFormat.Deb -> freeArgs.addAll("--linux-package-deps", debPackages.joinToString(","))
        TargetFormat.Rpm -> freeArgs.addAll("--linux-package-deps", rpmPackages.joinToString(","))
        else -> {}
    }
}

// jpackage's install script adds the menu entry with xdg-desktop-menu, which fails, and the whole install with it, where no desktop
// has made these folders yet (a bare window manager). jpackage's script can't be replaced from here, so the finished package is edited.
tasks.withType<AbstractJPackageTask>().matching { it.targetFormat == TargetFormat.Deb }.configureEach {
    val tools = project.objects.newInstance<Archives>()
    val packages = destinationDir
    val work = layout.buildDirectory.dir("debEdit")
    doLast {
        val deb = packages.get().asFile.listFiles().orEmpty().single { it.extension == "deb" }
        val dir = work.get().asFile
        val control = dir.resolve("control")
        tools.files.delete { delete(dir) }
        dir.mkdirs()
        // Only the control files are unpacked and put back: the program itself stays as jpackage compressed it.
        tools.exec.exec { commandLine("dpkg-deb", "-e", deb.path, control.path) }
        val script = control.resolve("postinst")
        val before = script.readText()
        val after = before.replaceFirst("xdg-desktop-menu install", "mkdir -p /usr/share/applications /usr/share/desktop-directories\nxdg-desktop-menu install")
        check(after != before) { "jpackage's postinst no longer calls xdg-desktop-menu: this edit needs another look" }
        script.writeText(after)
        // A .deb is an ar file of three members, the control archive before the data. The new one is gzip, which every dpkg reads
        // and every build machine can write: the one dpkg-deb made may be .zst, which tar cannot write without the zstd tool.
        val members = ByteArrayOutputStream()
        tools.exec.exec {
            commandLine("ar", "t", deb.path)
            standardOutput = members
        }
        val names = members.toString().lines()
        val archive = dir.resolve("control.tar.gz")
        tools.exec.exec { commandLine("tar", "--owner=0", "--group=0", "--numeric-owner", "-C", control.path, "-czf", archive.path, ".") }
        tools.exec.exec { commandLine("ar", "d", deb.path, names.single { it.startsWith("control.tar") }) }
        tools.exec.exec { commandLine("ar", "rb", names.single { it.startsWith("data.tar") }, deb.path, archive.path) }
        tools.files.delete { delete(dir) }
    }
}
