package com.easyadb.desktop

import java.io.File
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

/**
 * Copyright (c) 2026, 北京视达科科技有限责任公司 All rights reserved.
 * author：ZekeWang
 * date：2026/11/19
 * description：AWT 菜单中文乱码修复（托盘右键菜单等原生菜单）。
 *              成因：AWT 原生菜单（MenuItem/PopupMenu）走的是 JDK 1.1 遗留的
 *              PlatformFont 绘制链——按 fontconfig 声明的 componentFonts 逐字选
 *              物理字体，再用 TextOutA/TextOutW 输出。JDK 内置 fontconfig 只为
 *              GBK / GB18030 / windows-950 等编码定义了含中文字体的 sequence，
 *              UTF-8 仅剩 .UTF-8.hi / .UTF-8.ja 两条；因此当 file.encoding=UTF-8
 *              时 SansSerif 只解析出 [UTF8, WingDings, Symbol] 三个组件字体，
 *              中文无处可去，落到 dingbats 被编成 'G' 一类符号字节而显示乱码。
 *              修复：从 JDK 自带 lib/fontconfig.properties.src 复制一份，追加
 *              UTF-8 的中文字体序列后用 sun.awt.fontconfig 指向该副本。
 *              仅在默认字符集为 UTF-8 时生效（GBK 环境下 JDK 自带配置本就正常），
 *              且必须在任何 AWT 类加载前调用（FontConfiguration 首次初始化即定稿）。
 */
internal object AwtFontConfigPatch {

    /** JDK 私有属性：指定自定义 fontconfig 属性文件路径 */
    private const val FONT_CONFIG_PROPERTY = "sun.awt.fontconfig"

    /** 生成的自定义配置文件名（落在运行期临时目录下） */
    private const val PATCHED_FILE_NAME = "awt-fontconfig-utf8.properties"

    /**
     * UTF-8 编码下各逻辑字体的组件字体搜索序列。
     * 与 JDK 内置 config 中 GBK / GB18030 段同构：alphabetic 负责拉丁字符
     * （其 exclusion 已排除 CJK 区段，不会截走汉字），chinese-gb18030 负责中文，
     * dingbats/symbol 兜底符号。extb 覆盖扩展 B 区生僻字。
     *
     * 注意：不可追加 sequence.allfonts.UTF-8——解析时它与逐字体条目共用同一个
     * elcID，先出现的 allfonts 会先登记一个长度为 1 的数组，随后的逐字体条目
     * 复用它并按下标写入，越界抛 ArrayIndexOutOfBoundsException（已实测）。
     */
    private val UTF8_SEQUENCES = listOf(
        "sequence.sansserif.UTF-8=alphabetic,chinese-gb18030,dingbats,symbol,chinese-gb18030-extb",
        "sequence.serif.UTF-8=alphabetic,chinese-gb18030,dingbats,symbol,chinese-gb18030-extb",
        "sequence.monospaced.UTF-8=chinese-gb18030,alphabetic,dingbats,symbol,chinese-gb18030-extb",
        "sequence.dialog.UTF-8=alphabetic,chinese-gb18030,dingbats,symbol,chinese-gb18030-extb",
        "sequence.dialoginput.UTF-8=alphabetic,chinese-gb18030,dingbats,symbol,chinese-gb18030-extb"
    )

    /**
     * 按需生成并启用 UTF-8 中文菜单字体配置。
     *
     * @param targetDir 生成文件的存放目录（须可写，通常为应用临时目录）
     * @return 供启动日志记录的结果说明；无需处理时返回 null
     */
    fun apply(targetDir: File): String? {
        // 已由启动参数或上游代码显式指定配置时不覆盖
        if (System.getProperty(FONT_CONFIG_PROPERTY) != null) return null

        // 仅 UTF-8 需要补丁：GBK/GB18030 等编码 JDK 内置配置已含中文字体序列
        val encoding = Charset.defaultCharset().name()
        if (!encoding.equals("UTF-8", ignoreCase = true)) return null

        val source = File(System.getProperty("java.home"), "lib/fontconfig.properties.src")
        if (!source.isFile) {
            return "AWT 中文菜单字体补丁跳过：未找到 ${source.absolutePath}"
        }

        return try {
            // JDK 只保留 .src 文本模板（同目录的 fontconfig.bfc 是二进制编译产物，无法追加）
            val patched = buildString {
                append(source.readText(StandardCharsets.UTF_8))
                appendLine()
                appendLine()
                appendLine("# --- EasyADB: UTF-8 编码下的中文字体序列（安装包中文菜单乱码修复，勿删） ---")
                UTF8_SEQUENCES.forEach { appendLine(it) }
            }
            val output = File(targetDir, PATCHED_FILE_NAME)
            output.parentFile?.mkdirs()
            output.writeText(patched, StandardCharsets.UTF_8)
            System.setProperty(FONT_CONFIG_PROPERTY, output.absolutePath)
            "AWT 中文菜单字体补丁已启用：$output"
        } catch (e: Exception) {
            // 补丁失败不得阻断启动：菜单字体会退回 JDK 默认（UTF-8 下可能乱码）
            "AWT 中文菜单字体补丁失败：${e.message}"
        }
    }
}
