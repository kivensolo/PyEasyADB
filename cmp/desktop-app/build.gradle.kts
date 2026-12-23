plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlin.logging)
    runtimeOnly(libs.slf4j.simple)

    implementation(project(":platform"))
    implementation(project(":core"))
    implementation(project(":ui"))
}

compose.desktop {
    application {
        mainClass = "com.easyadb.desktop.MainKt"

        nativeDistributions {
            targetFormats(
                org.jetbrains.compose.desktop.application.dsl.TargetFormat.Msi,
                org.jetbrains.compose.desktop.application.dsl.TargetFormat.Dmg,
                org.jetbrains.compose.desktop.application.dsl.TargetFormat.Deb
            )

            packageName = "EasyADB"
            packageVersion = "2.0.0"
            vendor = "EasyADB"
            copyright = "© 2026 EasyADB contributors"
            description = "EasyPyADB - Compose Multiplatform rewrite"

            // jlink 按需模块：默认集(java.base/java.desktop/java.logging/jdk.crypto.ec)
            // + suggestModules 建议的 4 个（java.sql=SQLite JDBC、jdk.unsupported=协程/JNA 的 Unsafe）。
            // 运行时若报 NoClassDefFoundError/NoSuchMethodError 即缺模块，回这里补。
            modules("java.instrument", "java.prefs", "java.sql", "jdk.unsupported")

            windows {
                iconFile.set(project.file("icons/ic_app.ico"))
                menuGroup = "EasyADB"
                menu = true
                shortcut = true
                dirChooser = true
                // 按用户安装到 %LOCALAPPDATA%\Programs：运行目录 logs 可写
                // （日志约定写在运行目录下，Program Files 不可写）
                perUserInstall = true
                upgradeUuid = "321110fc-7cd8-480f-be13-630915dfef28"
            }
            macOS {
                bundleID = "com.easyadb.desktop"
            }
        }
    }
}

// ── MSI 安装向导定制（位图 + 现代文件夹选择器）──
// Compose 插件把 jpackage 的 --resource-dir 固定指向 build/compose/tmp/resources
// 并在执行前清空（Windows 下该目录始终为空），无法通过 freeArgs 注入自定义 WiX 资源；
// 因此 packageMsi 生成 MSI 后，用 WindowsInstaller COM 做两步原位定制（见 SP-9009/SP-9011）：
//   1) patch-msi-binary.ps1：替换 Binary 表中的 WixUI_Bmp_Dialog（493x312 大图页）
//      与 WixUI_Bmp_Banner（493x58 顶部横幅）；
//   2) patch-msi-dirpicker.ps1：注入 DirPickerCA 自定义动作（x64 原生 DLL，Binary 表携带），
//      把 InstallDirDlg 的「更改...」从经典 BrowseDlg 换成 Win 原生 IFileOpenDialog。
// 位图源文件见 packaging/wizard/；CA 源码见 packaging/dirpicker/。
tasks.matching { it.name == "packageMsi" || it.name == "packageReleaseMsi" }.configureEach {
    doLast {
        val wizardDir = project.file("packaging/wizard")
        val pickerDir = project.file("packaging/dirpicker")
        val msiCandidates = listOf(
            layout.buildDirectory.dir("compose/binaries/main/msi").get().asFile,
            layout.buildDirectory.dir("compose/binaries/main-release/msi").get().asFile
        )
        val msiFile = msiCandidates
            .flatMap { dir -> dir.listFiles { f -> f.extension == "msi" }?.toList() ?: emptyList() }
            .maxByOrNull { it.lastModified() }
            ?: throw GradleException("MSI 产物未找到，无法定制安装向导")
        val patchBinary = ProcessBuilder(
            "powershell", "-NoProfile", "-ExecutionPolicy", "Bypass",
            "-File", File(wizardDir, "patch-msi-binary.ps1").absolutePath,
            "-MsiPath", msiFile.absolutePath,
            "-DialogBmp", File(wizardDir, "WixUI_Bmp_Dialog.bmp").absolutePath,
            "-BannerBmp", File(wizardDir, "WixUI_Bmp_Banner.bmp").absolutePath
        ).inheritIO().start().waitFor()
        if (patchBinary != 0) throw GradleException("替换 MSI 安装向导位图失败，退出码 $patchBinary")
        val patchPicker = ProcessBuilder(
            "powershell", "-NoProfile", "-ExecutionPolicy", "Bypass",
            "-File", File(pickerDir, "patch-msi-dirpicker.ps1").absolutePath,
            "-MsiPath", msiFile.absolutePath,
            "-DllPath", File(pickerDir, "DirPickerCA.dll").absolutePath
        ).inheritIO().start().waitFor()
        if (patchPicker != 0) throw GradleException("注入现代文件夹选择器 CA 失败，退出码 $patchPicker")
    }
}
