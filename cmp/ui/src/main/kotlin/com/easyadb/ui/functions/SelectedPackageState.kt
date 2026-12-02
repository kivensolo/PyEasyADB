package com.easyadb.ui.functions

import androidx.compose.runtime.Stable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.prefs.Preferences

/** 已选包名的持久化键（与 Activity/Action/扩展参数共用 [AppParamState] Preferences 节点） */
const val KEY_SELECTED_PACKAGE = "selected_package"

/**
 * Copyright (c) 2026, 北京视达科科技有限责任公司 All rights reserved.
 * author：ZekeWong
 * date：2026/12/2
 * description：全局已选包名共享状态（常用命令 {pkg} 占位与功能卡执行的唯一真源），
 *              并负责自身持久化。
 *              「快捷操作」Tab 参数卡的包名输入框读写本状态；「常用命令」Tab 只读，
 *              用于 {pkg} 占位填充（未选择时显示 <package>）与执行/复制前的空值拦截。
 *              由 MainWindowScreen 层 remember 持有，生命周期与主窗口一致——内容 Tab 经
 *              AnimatedContent 切换会销毁重建面板，提升到本层后包名不随「快捷操作」面板
 *              销毁而丢失（原 AppParamPanel 局部 remember 的隐患）。
 *              持久化：构造时从 [prefs] 的 [key] 读初值（重启后默认选中上次的包名），
 *              [set]/[clear] 即时写回——包名是单一真源，落盘职责归本类，不交由消费面板
 *              （原 AppParamPanel 的 LaunchedEffect 仅持久化 Activity/Action/扩展参数，
 *              包名从未落盘，故重启即重置）。纯 Kotlin + MutableStateFlow：写线程安全、
 *              读写无锁；UI 写入应保持在主线程（点击回调），读取线程不限。与 ToastState
 *              同款显式向下传参，不做全局单例（单例会在多窗口/画廊预览间串状态）。
 */
@Stable
class SelectedPackageState(
    private val prefs: Preferences,
    key: String = KEY_SELECTED_PACKAGE
) {

    /** 已选包名的持久化键（与 Activity/Action/扩展参数共用 [AppParamState] 节点） */
    private val storageKey = key

    private val _packageName = MutableStateFlow(prefs.get(storageKey, ""))

    /** 已选包名（UI 观察用：collectAsState 后在重组作用域内读取，变化自动刷新） */
    val packageName: StateFlow<String> = _packageName.asStateFlow()

    /** 当前包名快照（非 UI 场景直读；不触发重组） */
    val current: String get() = _packageName.value

    /** 是否已有非空白包名（{pkg} 拦截判定） */
    val hasPackage: Boolean get() = _packageName.value.isNotBlank()

    /** 设置已选包名（原样保存并落盘；空白串等价于「未选择」） */
    fun set(value: String) {
        _packageName.value = value
        prefs.put(storageKey, value)
        prefs.flush()
    }

    /** 清空已选包名（落盘清空，重启后不再默认选中） */
    fun clear() {
        _packageName.value = ""
        prefs.put(storageKey, "")
        prefs.flush()
    }
}
