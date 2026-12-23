// ───────────────────────────────────────────────────────────────
// EasyADB MSI 自定义动作：用 Win 现代文件夹选择器替代 WixUI 经典 BrowseDlg。
//
// 导出函数 PickFolder 对应 MSI CustomAction 的 DLL 入口（Type=1，即 32 位
// 函数签名约定：DLL 本身仍编译为 x64，由安装进程决定宿主位数）。
//
// 逻辑：
//   1. 从 MSI 读取当前安装目录属性（默认 WIXUI_INSTALLDIR=INSTALLDIR）；
//   2. 弹出 IFileOpenDialog（FOS_PICKFOLDERS + FOS_FORCEFILESYSTEM），
//      Win7+ 起即为 Vista/Win10/Win11 风格原生文件夹选择对话框；
//   3. 用户选定 → 按 Property / PropertyDir / PropertyVolume 三段写回，
//      对齐 WixUI InstallDirDlg 的 SetTargetPath 三段式（见 SP）；
//   4. 用户取消 → 不改属性，安装向导停留在 InstallDirDlg。
//
// 构建：MinGW-w64 g++（x86_64），见 build-dirpicker.ps1。
// 注意事项：MSI 自定义动作宿主进程不保证已初始化 COM，须自行 CoInitializeEx。
// ───────────────────────────────────────────────────────────────
#define _WIN32_WINNT 0x0601
#define WIN32_LEAN_AND_MEAN
#include <windows.h>
#include <shobjidl.h>
#include <shlobj.h>
#include <string>

typedef unsigned __LONG32 MSIHANDLE;

extern "C" {
UINT WINAPI MsiGetPropertyW(MSIHANDLE hInstall, LPCWSTR szName, LPWSTR szValueBuf, DWORD *pcchValueBuf);
UINT WINAPI MsiSetPropertyW(MSIHANDLE hInstall, LPCWSTR szName, LPCWSTR szValue);
UINT WINAPI MsiFormatRecordW(MSIHANDLE hInstall, MSIHANDLE hRecord, LPWSTR szResultBuf, DWORD *pcchResultBuf);
}

namespace {

// 读取 MSI 属性并解析格式化引用（如 "[INSTALLDIR]"）。失败返回空串。
std::wstring GetProperty(MSIHANDLE hInstall, const wchar_t *name) {
    DWORD len = 0;
    MsiGetPropertyW(hInstall, name, nullptr, &len);
    if (len == 0) return std::wstring();
    std::wstring buf(len + 1, L'\0');
    DWORD cap = len + 1;
    if (MsiGetPropertyW(hInstall, name, &buf[0], &cap) != ERROR_SUCCESS) return std::wstring();
    buf.resize(cap);
    return buf;
}

// 把 "C:\Foo\Bar" 拆成三段，写回与 [_BrowseProperty] 兼容的三个属性。
void DispatchPath(MSIHANDLE hInstall, const wchar_t *propBase, const std::wstring &fullPath) {
    if (fullPath.empty()) return;

    std::wstring path = fullPath;
    // 去掉末尾多余反斜杠（root "C:\" 除外）
    while (path.size() > 3 && (path.back() == L'\\' || path.back() == L'/')) path.pop_back();

    std::wstring vol, dir, name;
    if (path.size() >= 2 && path[1] == L':') {
        vol = path.substr(0, 2); // "C:"
        size_t slash = path.find(L'\\', 2);
        if (slash != std::wstring::npos && slash + 1 < path.size()) {
            dir = path.substr(slash + 2);          // 去掉卷后的前导反斜杠
            size_t last = dir.find_last_of(L'\\');
            if (last != std::wstring::npos) {
                name = dir.substr(last + 1);
                dir  = dir.substr(0, last);
            } else {
                name = dir;
                dir.clear();
            }
        }
    } else if (!path.empty() && (path[0] == L'\\')) {
        // UNC 路径 \\server\share\dir：整体作为卷，其余为目录
        size_t p = path.find(L'\\', 2);
        if (p != std::wstring::npos) {
            p = path.find(L'\\', p + 1);
        }
        vol = (p == std::wstring::npos) ? path : path.substr(0, p);
        std::wstring rest = (p == std::wstring::npos) ? L"" : path.substr(p + 1);
        size_t last = rest.find_last_of(L'\\');
        if (last != std::wstring::npos) {
            name = rest.substr(last + 1);
            dir  = rest.substr(0, last);
        } else {
            name = rest;
        }
    } else {
        return;
    }

    std::wstring p(propBase);
    MsiSetPropertyW(hInstall, p.c_str(), path.c_str());
    MsiSetPropertyW(hInstall, (p + L"Volume").c_str(), vol.c_str());
    MsiSetPropertyW(hInstall, (p + L"Dir").c_str(), dir.c_str());
    MsiSetPropertyW(hInstall, (p + L"Name").c_str(), name.c_str());
}

} // namespace

extern "C" __declspec(dllexport) UINT __stdcall PickFolder(MSIHANDLE hInstall) {
    // CA 宿主不一定初始化过 COM，这里自行初始化（STA 以便弹模态对话框）
    HRESULT hrInit = CoInitializeEx(nullptr, COINIT_APARTMENTTHREADED | COINIT_DISABLE_OLE1DDE);
    bool needUninit = SUCCEEDED(hrInit);

    std::wstring propName = GetProperty(hInstall, L"WIXUI_INSTALLDIR");
    if (propName.empty()) propName = L"INSTALLDIR";
    std::wstring initial = GetProperty(hInstall, propName.c_str());

    IFileOpenDialog *dialog = nullptr;
    HRESULT hr = CoCreateInstance(CLSID_FileOpenDialog, nullptr, CLSCTX_INPROC_SERVER,
                                  IID_IFileOpenDialog, reinterpret_cast<void **>(&dialog));
    if (SUCCEEDED(hr) && dialog) {
        DWORD options = 0;
        if (SUCCEEDED(dialog->GetOptions(&options))) {
            dialog->SetOptions(options | FOS_PICKFOLDERS | FOS_FORCEFILESYSTEM | FOS_PATHMUSTEXIST);
        }
        if (!initial.empty()) {
            IShellItem *folder = nullptr;
            if (SUCCEEDED(SHCreateItemFromParsingName(initial.c_str(), nullptr, IID_IShellItem,
                                                     reinterpret_cast<void **>(&folder))) && folder) {
                dialog->SetFolder(folder);
                folder->Release();
            }
        }
        dialog->SetTitle(L"选择安装目录");

        hr = dialog->Show(nullptr);
        if (hr == S_OK) {
            IShellItem *result = nullptr;
            if (SUCCEEDED(dialog->GetResult(&result)) && result) {
                PWSTR pszPath = nullptr;
                if (SUCCEEDED(result->GetDisplayName(SIGDN_FILESYSPATH, &pszPath)) && pszPath) {
                    DispatchPath(hInstall, propName.c_str(), pszPath);
                    CoTaskMemFree(pszPath);
                }
                result->Release();
            }
        }
        dialog->Release();
    }

    if (needUninit) CoUninitialize();
    // 无论用户取消与否都返回成功，避免 MSI 直接报错；路径未变即停留原目录
    return ERROR_SUCCESS;
}
