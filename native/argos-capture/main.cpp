// Argos Capture Engine — Motor nativo de captura de tela e áudio para Windows 10/11 (x64)
// APIs públicas do Windows: Direct3D 11 + DXGI Desktop Duplication, Win32/DWM (PrintWindow/BitBlt),
// WASAPI (Loopback de áudio do sistema + Microfone) e MMCSS (AvSetMmThreadCharacteristicsW).
// Compilação: MSYS2 UCRT64 g++ -O2 -std=c++17 -static ...

#define WIN32_LEAN_AND_MEAN
#define NOMINMAX
#define COBJMACROS

#include <windows.h>
#include <dwmapi.h>
#include <d3d11.h>
#include <dxgi1_2.h>
#include <mmdeviceapi.h>
#include <audioclient.h>
#include <functiondiscoverykeys_devpkey.h>
#include <avrt.h>
#include <mmsystem.h>
#include <psapi.h>
#include <wrl/client.h>

#include <algorithm>
#include <atomic>
#include <chrono>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <deque>
#include <iostream>
#include <mutex>
#include <sstream>
#include <string>
#include <thread>
#include <vector>

using Microsoft::WRL::ComPtr;

// Flags WASAPI disponíveis no Windows 10+ (podem faltar em headers MinGW antigos)
#ifndef AUDCLNT_STREAMFLAGS_AUTOCONVERTPCM
#define AUDCLNT_STREAMFLAGS_AUTOCONVERTPCM 0x80000000
#endif
#ifndef AUDCLNT_STREAMFLAGS_SRC_DEFAULT_QUALITY
#define AUDCLNT_STREAMFLAGS_SRC_DEFAULT_QUALITY 0x08000000
#endif
#ifndef PW_RENDERFULLCONTENT
#define PW_RENDERFULLCONTENT 0x00000002
#endif
#ifndef DWMWA_CLOAKED
#define DWMWA_CLOAKED 14
#endif

static std::mutex g_stdoutMutex;

static std::string wideToUtf8(const std::wstring& w) {
    if (w.empty()) return "";
    int len = WideCharToMultiByte(CP_UTF8, 0, w.c_str(), (int)w.size(), nullptr, 0, nullptr, nullptr);
    if (len <= 0) return "";
    std::string out(len, '\0');
    WideCharToMultiByte(CP_UTF8, 0, w.c_str(), (int)w.size(), &out[0], len, nullptr, nullptr);
    return out;
}

static std::wstring utf8ToWide(const std::string& s) {
    if (s.empty()) return L"";
    int len = MultiByteToWideChar(CP_UTF8, 0, s.c_str(), (int)s.size(), nullptr, 0);
    if (len <= 0) return L"";
    std::wstring out(len, L'\0');
    MultiByteToWideChar(CP_UTF8, 0, s.c_str(), (int)s.size(), &out[0], len);
    return out;
}

static std::string jsonEscape(const std::string& s) {
    std::string out;
    out.reserve(s.size() + 8);
    for (unsigned char c : s) {
        switch (c) {
            case '"': out += "\\\""; break;
            case '\\': out += "\\\\"; break;
            case '\b': out += "\\b"; break;
            case '\f': out += "\\f"; break;
            case '\n': out += "\\n"; break;
            case '\r': out += "\\r"; break;
            case '\t': out += "\\t"; break;
            default:
                if (c < 0x20) {
                    char buf[8];
                    std::snprintf(buf, sizeof(buf), "\\u%04x", c);
                    out += buf;
                } else {
                    out.push_back((char)c);
                }
        }
    }
    return out;
}

static void emitJsonLine(const std::string& json) {
    std::lock_guard<std::mutex> lk(g_stdoutMutex);
    std::fwrite(json.data(), 1, json.size(), stdout);
    std::fputc('\n', stdout);
    std::fflush(stdout);
}

static void enableDpiAwareness() {
    HMODULE user32 = GetModuleHandleW(L"user32.dll");
    if (user32) {
        using Fn = BOOL(WINAPI*)(DPI_AWARENESS_CONTEXT);
        auto raw = reinterpret_cast<void*>(GetProcAddress(user32, "SetProcessDpiAwarenessContext"));
        auto fn = reinterpret_cast<Fn>(raw);
        if (fn) {
            fn(DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2);
            return;
        }
    }
    SetProcessDPIAware();
}

static int evenDim(int v) {
    return std::max(16, (v / 2) * 2);
}

// ============================================================================
// Listagem de Monitores
// ============================================================================

struct MonitorDesc {
    int index = 0;
    std::string deviceName;
    std::string friendlyName;
    int x = 0, y = 0, width = 0, height = 0;
    int refreshHz = 60;
    bool primary = false;
};

static std::vector<MonitorDesc> enumerateMonitors() {
    std::vector<MonitorDesc> result;
    struct Ctx { std::vector<MonitorDesc>* out; } ctx{ &result };

    EnumDisplayMonitors(nullptr, nullptr, [](HMONITOR hMon, HDC, LPRECT, LPARAM lp) -> BOOL {
        auto* c = reinterpret_cast<Ctx*>(lp);
        MONITORINFOEXW mi{};
        mi.cbSize = sizeof(mi);
        if (!GetMonitorInfoW(hMon, &mi)) return TRUE;

        MonitorDesc m;
        m.deviceName = wideToUtf8(mi.szDevice);
        m.x = mi.rcMonitor.left;
        m.y = mi.rcMonitor.top;
        m.width = mi.rcMonitor.right - mi.rcMonitor.left;
        m.height = mi.rcMonitor.bottom - mi.rcMonitor.top;
        m.primary = (mi.dwFlags & MONITORINFOF_PRIMARY) != 0;

        DEVMODEW dm{};
        dm.dmSize = sizeof(dm);
        if (EnumDisplaySettingsW(mi.szDevice, ENUM_CURRENT_SETTINGS, &dm) && dm.dmDisplayFrequency > 0) {
            m.refreshHz = (int)dm.dmDisplayFrequency;
        }

        DISPLAY_DEVICEW dd{};
        dd.cb = sizeof(dd);
        if (EnumDisplayDevicesW(mi.szDevice, 0, &dd, 0) && dd.DeviceString[0] != L'\0') {
            m.friendlyName = wideToUtf8(dd.DeviceString);
        }
        c->out->push_back(m);
        return TRUE;
    }, reinterpret_cast<LPARAM>(&ctx));

    std::sort(result.begin(), result.end(), [](const MonitorDesc& a, const MonitorDesc& b) {
        if (a.primary != b.primary) return a.primary;
        if (a.x != b.x) return a.x < b.x;
        return a.y < b.y;
    });
    for (size_t i = 0; i < result.size(); ++i) {
        result[i].index = (int)i;
        if (result[i].friendlyName.empty()) {
            result[i].friendlyName = "Monitor " + std::to_string(i + 1);
        }
    }
    return result;
}

static int cmdListMonitors() {
    auto mons = enumerateMonitors();
    std::ostringstream os;
    os << "[";
    for (size_t i = 0; i < mons.size(); ++i) {
        if (i) os << ",";
        const auto& m = mons[i];
        os << "{\"index\":" << m.index
           << ",\"device\":\"" << jsonEscape(m.deviceName) << "\""
           << ",\"name\":\"" << jsonEscape(m.friendlyName) << "\""
           << ",\"x\":" << m.x << ",\"y\":" << m.y
           << ",\"width\":" << m.width << ",\"height\":" << m.height
           << ",\"refreshHz\":" << m.refreshHz
           << ",\"primary\":" << (m.primary ? "true" : "false") << "}";
    }
    os << "]";
    emitJsonLine(os.str());
    return 0;
}

// ============================================================================
// Listagem de Janelas Capturáveis
// ============================================================================

struct WindowDesc {
    uint64_t hwnd = 0;
    std::string title;
    std::string processName;
    int x = 0, y = 0, width = 0, height = 0;
};

static std::string processNameOfWindow(HWND hwnd) {
    DWORD pid = 0;
    GetWindowThreadProcessId(hwnd, &pid);
    if (!pid) return "";
    HANDLE proc = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, FALSE, pid);
    if (!proc) return "";
    wchar_t buf[MAX_PATH]{};
    DWORD len = MAX_PATH;
    std::string name;
    if (QueryFullProcessImageNameW(proc, 0, buf, &len)) {
        std::wstring full(buf, len);
        size_t pos = full.find_last_of(L"\\/");
        name = wideToUtf8(pos == std::wstring::npos ? full : full.substr(pos + 1));
    }
    CloseHandle(proc);
    return name;
}

static int cmdListWindows() {
    std::vector<WindowDesc> list;
    EnumWindows([](HWND hwnd, LPARAM lp) -> BOOL {
        auto* out = reinterpret_cast<std::vector<WindowDesc>*>(lp);
        if (!IsWindowVisible(hwnd) || IsIconic(hwnd)) return TRUE;

        DWORD cloaked = 0;
        if (SUCCEEDED(DwmGetWindowAttribute(hwnd, DWMWA_CLOAKED, &cloaked, sizeof(cloaked))) && cloaked != 0) {
            return TRUE;
        }
        LONG_PTR exStyle = GetWindowLongPtrW(hwnd, GWL_EXSTYLE);
        if (exStyle & WS_EX_TOOLWINDOW) return TRUE;

        int titleLen = GetWindowTextLengthW(hwnd);
        if (titleLen <= 0) return TRUE;
        std::wstring titleW(titleLen + 1, L'\0');
        int copied = GetWindowTextW(hwnd, &titleW[0], titleLen + 1);
        titleW.resize(std::max(0, copied));
        if (titleW.empty()) return TRUE;

        RECT rc{};
        if (!GetWindowRect(hwnd, &rc)) return TRUE;
        int w = rc.right - rc.left;
        int h = rc.bottom - rc.top;
        if (w < 80 || h < 60) return TRUE;

        WindowDesc wd;
        wd.hwnd = reinterpret_cast<uint64_t>(hwnd);
        wd.title = wideToUtf8(titleW);
        wd.processName = processNameOfWindow(hwnd);
        wd.x = rc.left;
        wd.y = rc.top;
        wd.width = w;
        wd.height = h;
        out->push_back(std::move(wd));
        return TRUE;
    }, reinterpret_cast<LPARAM>(&list));

    std::ostringstream os;
    os << "[";
    for (size_t i = 0; i < list.size(); ++i) {
        if (i) os << ",";
        const auto& w = list[i];
        os << "{\"hwnd\":" << w.hwnd
           << ",\"title\":\"" << jsonEscape(w.title) << "\""
           << ",\"process\":\"" << jsonEscape(w.processName) << "\""
           << ",\"x\":" << w.x << ",\"y\":" << w.y
           << ",\"width\":" << w.width << ",\"height\":" << w.height << "}";
    }
    os << "]";
    emitJsonLine(os.str());
    return 0;
}

// ============================================================================
// Listagem de Dispositivos de Áudio WASAPI
// ============================================================================

struct AudioDeviceDesc {
    std::string id;
    std::string name;
    bool isDefault = false;
};

static std::string readDeviceFriendlyName(IMMDevice* dev) {
    ComPtr<IPropertyStore> store;
    if (FAILED(dev->OpenPropertyStore(STGM_READ, &store)) || !store) return "Dispositivo de áudio";
    PROPVARIANT pv;
    PropVariantInit(&pv);
    std::string name = "Dispositivo de áudio";
    if (SUCCEEDED(store->GetValue(PKEY_Device_FriendlyName, &pv)) && pv.vt == VT_LPWSTR && pv.pwszVal) {
        name = wideToUtf8(pv.pwszVal);
    }
    PropVariantClear(&pv);
    return name;
}

static std::vector<AudioDeviceDesc> enumerateAudioDevices(EDataFlow flow) {
    std::vector<AudioDeviceDesc> out;
    ComPtr<IMMDeviceEnumerator> enumerator;
    if (FAILED(CoCreateInstance(__uuidof(MMDeviceEnumerator), nullptr, CLSCTX_ALL, IID_PPV_ARGS(&enumerator)))) {
        return out;
    }

    std::string defaultId;
    ComPtr<IMMDevice> defDev;
    if (SUCCEEDED(enumerator->GetDefaultAudioEndpoint(flow, eConsole, &defDev)) && defDev) {
        LPWSTR wid = nullptr;
        if (SUCCEEDED(defDev->GetId(&wid)) && wid) {
            defaultId = wideToUtf8(wid);
            CoTaskMemFree(wid);
        }
    }

    ComPtr<IMMDeviceCollection> col;
    if (FAILED(enumerator->EnumAudioEndpoints(flow, DEVICE_STATE_ACTIVE, &col)) || !col) return out;
    UINT count = 0;
    col->GetCount(&count);
    for (UINT i = 0; i < count; ++i) {
        ComPtr<IMMDevice> dev;
        if (FAILED(col->Item(i, &dev)) || !dev) continue;
        LPWSTR wid = nullptr;
        if (FAILED(dev->GetId(&wid)) || !wid) continue;
        AudioDeviceDesc d;
        d.id = wideToUtf8(wid);
        CoTaskMemFree(wid);
        d.name = readDeviceFriendlyName(dev.Get());
        d.isDefault = (!defaultId.empty() && d.id == defaultId);
        out.push_back(std::move(d));
    }
    return out;
}

static int cmdListAudio() {
    CoInitializeEx(nullptr, COINIT_MULTITHREADED);
    auto outputs = enumerateAudioDevices(eRender);
    auto inputs = enumerateAudioDevices(eCapture);
    std::ostringstream os;
    os << "{\"outputs\":[";
    for (size_t i = 0; i < outputs.size(); ++i) {
        if (i) os << ",";
        os << "{\"id\":\"" << jsonEscape(outputs[i].id)
           << "\",\"name\":\"" << jsonEscape(outputs[i].name)
           << "\",\"default\":" << (outputs[i].isDefault ? "true" : "false") << "}";
    }
    os << "],\"inputs\":[";
    for (size_t i = 0; i < inputs.size(); ++i) {
        if (i) os << ",";
        os << "{\"id\":\"" << jsonEscape(inputs[i].id)
           << "\",\"name\":\"" << jsonEscape(inputs[i].name)
           << "\",\"default\":" << (inputs[i].isDefault ? "true" : "false") << "}";
    }
    os << "]}";
    emitJsonLine(os.str());
    CoUninitialize();
    return 0;
}

// ============================================================================
// Captura de Vídeo: DXGI Desktop Duplication (D3D11) + Fallback GDI/PrintWindow
// ============================================================================

class GdiScreenGrabber {
public:
    ~GdiScreenGrabber() { release(); }

    bool init(int w, int h) {
        if (w == width_ && h == height_ && memDc_) return true;
        release();
        HDC screen = GetDC(nullptr);
        if (!screen) return false;
        memDc_ = CreateCompatibleDC(screen);
        BITMAPINFO bi{};
        bi.bmiHeader.biSize = sizeof(BITMAPINFOHEADER);
        bi.bmiHeader.biWidth = w;
        bi.bmiHeader.biHeight = -h; // top-down BGRA
        bi.bmiHeader.biPlanes = 1;
        bi.bmiHeader.biBitCount = 32;
        bi.bmiHeader.biCompression = BI_RGB;
        bitmap_ = CreateDIBSection(memDc_, &bi, DIB_RGB_COLORS, &bits_, nullptr, 0);
        ReleaseDC(nullptr, screen);
        if (!bitmap_ || !bits_) {
            release();
            return false;
        }
        oldObj_ = SelectObject(memDc_, bitmap_);
        width_ = w;
        height_ = h;
        return true;
    }

    bool grabRect(int x, int y, int w, int h, bool drawCursor, uint8_t* dst) {
        if (!init(w, h)) return false;
        HDC screen = GetDC(nullptr);
        if (!screen) return false;
        BOOL ok = BitBlt(memDc_, 0, 0, w, h, screen, x, y, SRCCOPY | CAPTUREBLT);
        ReleaseDC(nullptr, screen);
        if (!ok) return false;
        if (drawCursor) paintCursor(memDc_, x, y);
        GdiFlush();
        std::memcpy(dst, bits_, (size_t)w * (size_t)h * 4);
        return true;
    }

    bool grabWindow(HWND hwnd, int outW, int outH, bool drawCursor, uint8_t* dst) {
        if (!IsWindow(hwnd) || !init(outW, outH)) return false;
        RECT rc{};
        if (!GetWindowRect(hwnd, &rc)) return false;
        int winW = std::max(1, (int)(rc.right - rc.left));
        int winH = std::max(1, (int)(rc.bottom - rc.top));

        // Limpa fundo em preto para caso a janela redimensione durante a gravação
        std::memset(bits_, 0, (size_t)outW * (size_t)outH * 4);

        HDC srcDc = CreateCompatibleDC(memDc_);
        BITMAPINFO bi{};
        bi.bmiHeader.biSize = sizeof(BITMAPINFOHEADER);
        bi.bmiHeader.biWidth = winW;
        bi.bmiHeader.biHeight = -winH;
        bi.bmiHeader.biPlanes = 1;
        bi.bmiHeader.biBitCount = 32;
        bi.bmiHeader.biCompression = BI_RGB;
        void* winBits = nullptr;
        HBITMAP winBmp = CreateDIBSection(srcDc, &bi, DIB_RGB_COLORS, &winBits, nullptr, 0);
        if (!winBmp) {
            DeleteDC(srcDc);
            return false;
        }
        HGDIOBJ prev = SelectObject(srcDc, winBmp);

        BOOL ok = PrintWindow(hwnd, srcDc, PW_RENDERFULLCONTENT);
        if (!ok) ok = PrintWindow(hwnd, srcDc, 0);
        if (!ok) {
            HDC screen = GetDC(nullptr);
            if (screen) {
                ok = BitBlt(srcDc, 0, 0, winW, winH, screen, rc.left, rc.top, SRCCOPY | CAPTUREBLT);
                ReleaseDC(nullptr, screen);
            }
        }
        if (ok) {
            if (drawCursor) paintCursor(srcDc, rc.left, rc.top);
            int copyW = std::min(winW, outW);
            int copyH = std::min(winH, outH);
            BitBlt(memDc_, 0, 0, copyW, copyH, srcDc, 0, 0, SRCCOPY);
            GdiFlush();
            std::memcpy(dst, bits_, (size_t)outW * (size_t)outH * 4);
        }
        SelectObject(srcDc, prev);
        DeleteObject(winBmp);
        DeleteDC(srcDc);
        return ok != FALSE;
    }

    static void paintCursor(HDC targetDc, int originX, int originY) {
        CURSORINFO ci{};
        ci.cbSize = sizeof(ci);
        if (!GetCursorInfo(&ci) || !(ci.flags & CURSOR_SHOWING) || !ci.hCursor) return;
        ICONINFO ii{};
        int hotX = 0, hotY = 0;
        if (GetIconInfo(ci.hCursor, &ii)) {
            hotX = (int)ii.xHotspot;
            hotY = (int)ii.yHotspot;
            if (ii.hbmMask) DeleteObject(ii.hbmMask);
            if (ii.hbmColor) DeleteObject(ii.hbmColor);
        }
        DrawIconEx(targetDc, ci.ptScreenPos.x - originX - hotX, ci.ptScreenPos.y - originY - hotY,
                   ci.hCursor, 0, 0, 0, nullptr, DI_NORMAL);
    }

private:
    void release() {
        if (memDc_ && oldObj_) SelectObject(memDc_, oldObj_);
        if (bitmap_) DeleteObject(bitmap_);
        if (memDc_) DeleteDC(memDc_);
        memDc_ = nullptr;
        bitmap_ = nullptr;
        oldObj_ = nullptr;
        bits_ = nullptr;
        width_ = height_ = 0;
    }

    HDC memDc_ = nullptr;
    HBITMAP bitmap_ = nullptr;
    HGDIOBJ oldObj_ = nullptr;
    void* bits_ = nullptr;
    int width_ = 0;
    int height_ = 0;
};

class DxgiDuplicator {
public:
    bool initForRect(int x, int y, int w, int h) {
        release();
        ComPtr<IDXGIFactory1> factory;
        if (FAILED(CreateDXGIFactory1(IID_PPV_ARGS(&factory)))) return false;

        int cx = x + w / 2;
        int cy = y + h / 2;

        for (UINT a = 0; ; ++a) {
            ComPtr<IDXGIAdapter1> adapter;
            if (factory->EnumAdapters1(a, &adapter) == DXGI_ERROR_NOT_FOUND) break;
            for (UINT o = 0; ; ++o) {
                ComPtr<IDXGIOutput> output;
                if (adapter->EnumOutputs(o, &output) == DXGI_ERROR_NOT_FOUND) break;
                DXGI_OUTPUT_DESC desc{};
                if (FAILED(output->GetDesc(&desc))) continue;
                const RECT& r = desc.DesktopCoordinates;
                if (cx >= r.left && cx < r.right && cy >= r.top && cy < r.bottom) {
                    // Verifica se a região inteira cabe dentro deste monitor (senão usa GDI multi-monitor)
                    if (x < r.left || y < r.top || (x + w) > r.right || (y + h) > r.bottom) {
                        return false;
                    }
                    D3D_FEATURE_LEVEL fl{};
                    HRESULT hr = D3D11CreateDevice(
                        adapter.Get(), D3D_DRIVER_TYPE_UNKNOWN, nullptr, 0,
                        nullptr, 0, D3D11_SDK_VERSION, &device_, &fl, &context_);
                    if (FAILED(hr)) return false;

                    ComPtr<IDXGIOutput1> output1;
                    if (FAILED(output.As(&output1))) return false;
                    hr = output1->DuplicateOutput(device_.Get(), &dupl_);
                    if (FAILED(hr)) {
                        release();
                        return false;
                    }

                    D3D11_TEXTURE2D_DESC td{};
                    td.Width = (UINT)w;
                    td.Height = (UINT)h;
                    td.MipLevels = 1;
                    td.ArraySize = 1;
                    td.Format = DXGI_FORMAT_B8G8R8A8_UNORM;
                    td.SampleDesc.Count = 1;
                    td.Usage = D3D11_USAGE_STAGING;
                    td.CPUAccessFlags = D3D11_CPU_ACCESS_READ;
                    if (FAILED(device_->CreateTexture2D(&td, nullptr, &staging_))) {
                        release();
                        return false;
                    }

                    originX_ = x;
                    originY_ = y;
                    subX_ = x - r.left;
                    subY_ = y - r.top;
                    width_ = w;
                    height_ = h;
                    hasFrame_ = false;
                    return true;
                }
            }
        }
        return false;
    }

    // Retorna: 1 = novo frame copiado em dst, 0 = sem alteração (timeout), -1 = acesso perdido/erro
    int grab(uint8_t* dst, bool drawCursor, UINT timeoutMs = 8) {
        if (!dupl_) return -1;
        DXGI_OUTDUPL_FRAME_INFO info{};
        ComPtr<IDXGIResource> res;
        HRESULT hr = dupl_->AcquireNextFrame(timeoutMs, &info, &res);
        if (hr == DXGI_ERROR_WAIT_TIMEOUT) {
            return 0;
        }
        if (FAILED(hr)) {
            return -1;
        }

        int rc = -1;
        ComPtr<ID3D11Texture2D> desktopTex;
        if (SUCCEEDED(res.As(&desktopTex))) {
            D3D11_BOX box{};
            box.left = (UINT)subX_;
            box.top = (UINT)subY_;
            box.front = 0;
            box.right = (UINT)(subX_ + width_);
            box.bottom = (UINT)(subY_ + height_);
            box.back = 1;
            context_->CopySubresourceRegion(staging_.Get(), 0, 0, 0, 0, desktopTex.Get(), 0, &box);

            D3D11_MAPPED_SUBRESOURCE mapped{};
            if (SUCCEEDED(context_->Map(staging_.Get(), 0, D3D11_MAP_READ, 0, &mapped))) {
                const uint8_t* src = static_cast<const uint8_t*>(mapped.pData);
                const size_t rowBytes = (size_t)width_ * 4;
                for (int row = 0; row < height_; ++row) {
                    std::memcpy(dst + row * rowBytes, src + (size_t)row * mapped.RowPitch, rowBytes);
                }
                context_->Unmap(staging_.Get(), 0);
                if (drawCursor) {
                    overlayCursorOnBgra(dst, width_, height_, originX_, originY_);
                }
                hasFrame_ = true;
                rc = 1;
            }
        }
        dupl_->ReleaseFrame();
        return rc;
    }

    bool hasFrame() const { return hasFrame_; }

    void release() {
        staging_.Reset();
        dupl_.Reset();
        context_.Reset();
        device_.Reset();
        hasFrame_ = false;
    }

private:
    static void overlayCursorOnBgra(uint8_t* bgra, int w, int h, int originX, int originY) {
        CURSORINFO ci{};
        ci.cbSize = sizeof(ci);
        if (!GetCursorInfo(&ci) || !(ci.flags & CURSOR_SHOWING) || !ci.hCursor) return;

        ICONINFO ii{};
        int hotX = 0, hotY = 0;
        if (GetIconInfo(ci.hCursor, &ii)) {
            hotX = (int)ii.xHotspot;
            hotY = (int)ii.yHotspot;
            if (ii.hbmMask) DeleteObject(ii.hbmMask);
            if (ii.hbmColor) DeleteObject(ii.hbmColor);
        }
        int cx = ci.ptScreenPos.x - originX - hotX;
        int cy = ci.ptScreenPos.y - originY - hotY;
        const int cw = 48, ch = 48;
        if (cx >= w || cy >= h || cx + cw <= 0 || cy + ch <= 0) return;

        // Copia apenas o patch 48x48 sob o cursor, desenha o ícone com DrawIconEx e devolve ao buffer
        HDC screen = GetDC(nullptr);
        if (!screen) return;
        HDC dc = CreateCompatibleDC(screen);
        BITMAPINFO bi{};
        bi.bmiHeader.biSize = sizeof(BITMAPINFOHEADER);
        bi.bmiHeader.biWidth = cw;
        bi.bmiHeader.biHeight = -ch;
        bi.bmiHeader.biPlanes = 1;
        bi.bmiHeader.biBitCount = 32;
        bi.bmiHeader.biCompression = BI_RGB;
        void* pBits = nullptr;
        HBITMAP bmp = CreateDIBSection(dc, &bi, DIB_RGB_COLORS, &pBits, nullptr, 0);
        ReleaseDC(nullptr, screen);
        if (!bmp || !pBits) {
            if (bmp) DeleteObject(bmp);
            DeleteDC(dc);
            return;
        }
        HGDIOBJ old = SelectObject(dc, bmp);
        uint8_t* patch = static_cast<uint8_t*>(pBits);
        std::memset(patch, 0, cw * ch * 4);

        for (int py = 0; py < ch; ++py) {
            int sy = cy + py;
            if (sy < 0 || sy >= h) continue;
            for (int px = 0; px < cw; ++px) {
                int sx = cx + px;
                if (sx < 0 || sx >= w) continue;
                std::memcpy(patch + (py * cw + px) * 4, bgra + ((size_t)sy * w + sx) * 4, 4);
            }
        }
        DrawIconEx(dc, 0, 0, ci.hCursor, 0, 0, 0, nullptr, DI_NORMAL);
        GdiFlush();
        for (int py = 0; py < ch; ++py) {
            int sy = cy + py;
            if (sy < 0 || sy >= h) continue;
            for (int px = 0; px < cw; ++px) {
                int sx = cx + px;
                if (sx < 0 || sx >= w) continue;
                std::memcpy(bgra + ((size_t)sy * w + sx) * 4, patch + (py * cw + px) * 4, 4);
            }
        }
        SelectObject(dc, old);
        DeleteObject(bmp);
        DeleteDC(dc);
    }

    ComPtr<ID3D11Device> device_;
    ComPtr<ID3D11DeviceContext> context_;
    ComPtr<IDXGIOutputDuplication> dupl_;
    ComPtr<ID3D11Texture2D> staging_;
    int originX_ = 0, originY_ = 0;
    int subX_ = 0, subY_ = 0;
    int width_ = 0, height_ = 0;
    bool hasFrame_ = false;
};

// ============================================================================
// Captura de Áudio WASAPI (Loopback do Sistema + Microfone) + Mixer 48 kHz
// ============================================================================

class AudioRingBuffer {
public:
    explicit AudioRingBuffer(size_t maxFloats = 48000 * 2 * 2) : maxFloats_(maxFloats) {}

    void push(const float* data, size_t count) {
        std::lock_guard<std::mutex> lk(mu_);
        if (buf_.size() + count > maxFloats_) {
            size_t drop = (buf_.size() + count) - maxFloats_;
            if (drop >= buf_.size()) buf_.clear();
            else buf_.erase(buf_.begin(), buf_.begin() + drop);
        }
        buf_.insert(buf_.end(), data, data + count);
    }

    size_t pop(float* out, size_t count) {
        std::lock_guard<std::mutex> lk(mu_);
        size_t avail = std::min(count, buf_.size());
        for (size_t i = 0; i < avail; ++i) out[i] = buf_[i];
        buf_.erase(buf_.begin(), buf_.begin() + avail);
        return avail;
    }

    void clear() {
        std::lock_guard<std::mutex> lk(mu_);
        buf_.clear();
    }

private:
    std::mutex mu_;
    std::deque<float> buf_;
    size_t maxFloats_;
};

class WasapiCaptureStream {
public:
    WasapiCaptureStream(bool loopback, std::string deviceId, std::atomic<bool>& running,
                        std::atomic<bool>& paused, std::atomic<float>& gain, std::atomic<float>& level)
        : loopback_(loopback), deviceId_(std::move(deviceId)), running_(running),
          paused_(paused), gain_(gain), level_(level) {}

    void start() {
        thread_ = std::thread([this]() { run(); });
    }

    void join() {
        if (thread_.joinable()) thread_.join();
    }

    AudioRingBuffer& ring() { return ring_; }

private:
    void run() {
        CoInitializeEx(nullptr, COINIT_MULTITHREADED);
        DWORD mmcssTask = 0;
        HANDLE mmcss = AvSetMmThreadCharacteristicsW(L"Pro Audio", &mmcssTask);

        ComPtr<IMMDeviceEnumerator> enumerator;
        if (SUCCEEDED(CoCreateInstance(__uuidof(MMDeviceEnumerator), nullptr, CLSCTX_ALL, IID_PPV_ARGS(&enumerator)))) {
            ComPtr<IMMDevice> device;
            EDataFlow flow = loopback_ ? eRender : eCapture;
            HRESULT hr = E_FAIL;
            if (!deviceId_.empty() && deviceId_ != "default") {
                std::wstring wid = utf8ToWide(deviceId_);
                hr = enumerator->GetDevice(wid.c_str(), &device);
            }
            if (FAILED(hr) || !device) {
                hr = enumerator->GetDefaultAudioEndpoint(flow, eConsole, &device);
            }

            ComPtr<IAudioClient> client;
            if (SUCCEEDED(hr) && device && SUCCEEDED(device->Activate(__uuidof(IAudioClient), CLSCTX_ALL, nullptr, (void**)&client))) {
                WAVEFORMATEXTENSIBLE wf{};
                wf.Format.wFormatTag = WAVE_FORMAT_EXTENSIBLE;
                wf.Format.nChannels = 2;
                wf.Format.nSamplesPerSec = 48000;
                wf.Format.wBitsPerSample = 32;
                wf.Format.nBlockAlign = 8;
                wf.Format.nAvgBytesPerSec = 48000 * 8;
                wf.Format.cbSize = 22;
                wf.Samples.wValidBitsPerSample = 32;
                wf.dwChannelMask = SPEAKER_FRONT_LEFT | SPEAKER_FRONT_RIGHT;
                static const GUID kIeeeFloat = {0x00000003, 0x0000, 0x0010, {0x80, 0x00, 0x00, 0xaa, 0x00, 0x38, 0x9b, 0x71}};
                wf.SubFormat = kIeeeFloat;

                DWORD flags = AUDCLNT_STREAMFLAGS_AUTOCONVERTPCM | AUDCLNT_STREAMFLAGS_SRC_DEFAULT_QUALITY;
                if (loopback_) flags |= AUDCLNT_STREAMFLAGS_LOOPBACK;

                REFERENCE_TIME dur = 500000; // 50 ms
                hr = client->Initialize(AUDCLNT_SHAREMODE_SHARED, flags, dur, 0, &wf.Format, nullptr);
                if (FAILED(hr)) {
                    // Fallback para PCM float simples
                    WAVEFORMATEX wfSimple{};
                    wfSimple.wFormatTag = WAVE_FORMAT_IEEE_FLOAT;
                    wfSimple.nChannels = 2;
                    wfSimple.nSamplesPerSec = 48000;
                    wfSimple.wBitsPerSample = 32;
                    wfSimple.nBlockAlign = 8;
                    wfSimple.nAvgBytesPerSec = 48000 * 8;
                    hr = client->Initialize(AUDCLNT_SHAREMODE_SHARED, flags, dur, 0, &wfSimple, nullptr);
                }

                ComPtr<IAudioCaptureClient> cap;
                if (SUCCEEDED(hr) && SUCCEEDED(client->GetService(IID_PPV_ARGS(&cap))) && SUCCEEDED(client->Start())) {
                    std::vector<float> tmp;
                    while (running_.load(std::memory_order_relaxed)) {
                        UINT32 pktLen = 0;
                        if (FAILED(cap->GetNextPacketSize(&pktLen))) break;
                        if (pktLen == 0) {
                            Sleep(4);
                            continue;
                        }
                        while (pktLen > 0 && running_.load(std::memory_order_relaxed)) {
                            BYTE* data = nullptr;
                            UINT32 frames = 0;
                            DWORD bufFlags = 0;
                            if (FAILED(cap->GetBuffer(&data, &frames, &bufFlags, nullptr, nullptr))) break;

                            size_t samples = (size_t)frames * 2;
                            tmp.resize(samples);
                            if (bufFlags & AUDCLNT_BUFFERFLAGS_SILENT) {
                                std::fill(tmp.begin(), tmp.end(), 0.0f);
                            } else {
                                std::memcpy(tmp.data(), data, samples * sizeof(float));
                            }
                            cap->ReleaseBuffer(frames);

                            float g = gain_.load(std::memory_order_relaxed);
                            double sumSq = 0.0;
                            for (size_t i = 0; i < samples; ++i) {
                                float v = tmp[i] * g;
                                tmp[i] = v;
                                sumSq += (double)v * (double)v;
                            }
                            float rms = samples > 0 ? (float)std::sqrt(sumSq / (double)samples) : 0.0f;
                            float scaled = std::min(1.0f, rms * 2.8f);
                            float prev = level_.load(std::memory_order_relaxed);
                            level_.store(scaled > prev ? scaled : prev * 0.85f + scaled * 0.15f, std::memory_order_relaxed);

                            if (!paused_.load(std::memory_order_relaxed)) {
                                ring_.push(tmp.data(), samples);
                            }
                            if (FAILED(cap->GetNextPacketSize(&pktLen))) break;
                        }
                    }
                    client->Stop();
                }
            }
        }

        if (mmcss) AvRevertMmThreadCharacteristics(mmcss);
        CoUninitialize();
    }

    bool loopback_;
    std::string deviceId_;
    std::atomic<bool>& running_;
    std::atomic<bool>& paused_;
    std::atomic<float>& gain_;
    std::atomic<float>& level_;
    AudioRingBuffer ring_;
    std::thread thread_;
};

// ============================================================================
// Named Pipe Helper
// ============================================================================

// ============================================================================
// Modo --audio-meters (medidores VU em tempo real sem gravar)
// ============================================================================

struct CaptureArgs {
    std::string source = "monitor";
    int monitorIndex = 0;
    uint64_t hwnd = 0;
    int rx = 0, ry = 0, rw = 1280, rh = 720;
    int fps = 60;
    bool cursor = true;
    std::string videoPipe;
    std::string audioPipe;
    bool sysAudio = true;
    std::string sysDevice = "default";
    float sysGain = 1.0f;
    bool micAudio = false;
    std::string micDevice = "default";
    float micGain = 1.0f;
};

static int cmdAudioMeters(const CaptureArgs& cfg) {
    std::atomic<bool> running{ true };
    std::atomic<bool> paused{ true }; // não acumula no ring buffer
    std::atomic<float> sysGain{ cfg.sysGain };
    std::atomic<float> micGain{ cfg.micGain };
    std::atomic<float> sysLevel{ 0.0f };
    std::atomic<float> micLevel{ 0.0f };

    std::unique_ptr<WasapiCaptureStream> sysStream, micStream;
    if (cfg.sysAudio) {
        sysStream = std::make_unique<WasapiCaptureStream>(true, cfg.sysDevice, running, paused, sysGain, sysLevel);
        sysStream->start();
    }
    if (cfg.micAudio) {
        micStream = std::make_unique<WasapiCaptureStream>(false, cfg.micDevice, running, paused, micGain, micLevel);
        micStream->start();
    }

    std::thread ctrl([&]() {
        std::string line;
        while (std::getline(std::cin, line)) {
            if (line == "STOP") { running.store(false); break; }
            else if (line.rfind("VOL_SYS ", 0) == 0) sysGain.store(std::stof(line.substr(8)));
            else if (line.rfind("VOL_MIC ", 0) == 0) micGain.store(std::stof(line.substr(8)));
        }
        running.store(false);
    });

    while (running.load()) {
        float sl = sysLevel.load();
        float ml = micLevel.load();
        sysLevel.store(sl * 0.85f);
        micLevel.store(ml * 0.85f);
        char buf[160];
        std::snprintf(buf, sizeof(buf), "{\"type\":\"levels\",\"sysLevel\":%.3f,\"micLevel\":%.3f}", sl, ml);
        emitJsonLine(buf);
        Sleep(60);
    }

    if (sysStream) sysStream->join();
    if (micStream) micStream->join();
    if (ctrl.joinable()) ctrl.detach();
    return 0;
}

// ============================================================================
// Modo --capture (Gravação principal de vídeo + áudio)
// ============================================================================

static int cmdCapture(const CaptureArgs& cfg) {
    timeBeginPeriod(1);

    int capX = 0, capY = 0, capW = 0, capH = 0;
    HWND targetHwnd = reinterpret_cast<HWND>(cfg.hwnd);

    if (cfg.source == "monitor") {
        auto mons = enumerateMonitors();
        if (mons.empty()) {
            emitJsonLine("{\"type\":\"error\",\"message\":\"Nenhum monitor encontrado\"}");
            timeEndPeriod(1);
            return 1;
        }
        const auto& m = mons[std::clamp(cfg.monitorIndex, 0, (int)mons.size() - 1)];
        capX = m.x;
        capY = m.y;
        capW = evenDim(m.width);
        capH = evenDim(m.height);
    } else if (cfg.source == "region") {
        capX = cfg.rx;
        capY = cfg.ry;
        capW = evenDim(cfg.rw);
        capH = evenDim(cfg.rh);
    } else if (cfg.source == "window") {
        if (!IsWindow(targetHwnd)) {
            emitJsonLine("{\"type\":\"error\",\"message\":\"Janela selecionada não está mais aberta\"}");
            timeEndPeriod(1);
            return 1;
        }
        RECT rc{};
        GetWindowRect(targetHwnd, &rc);
        capX = rc.left;
        capY = rc.top;
        capW = evenDim(std::max(64, (int)(rc.right - rc.left)));
        capH = evenDim(std::max(64, (int)(rc.bottom - rc.top)));
    } else {
        emitJsonLine("{\"type\":\"error\",\"message\":\"Fonte de captura desconhecida\"}");
        timeEndPeriod(1);
        return 1;
    }

    DxgiDuplicator dxgi;
    GdiScreenGrabber gdi;
    bool useDxgi = false;
    std::string method = "gdi";

    if (cfg.source == "monitor" || cfg.source == "region") {
        useDxgi = dxgi.initForRect(capX, capY, capW, capH);
        method = useDxgi ? "dxgi" : "gdi";
    } else {
        method = "printwindow";
    }

    // Cria Named Pipes em modo OVERLAPPED ANTES de avisar "ready" para evitar deadlock de abertura no FFmpeg
    // (o FFmpeg abre e lê o 1o frame do pipe de vídeo ANTES de abrir o pipe de áudio!).
    std::wstring wVideoPipe = utf8ToWide(cfg.videoPipe);
    HANDLE hVideoPipe = CreateNamedPipeW(
        wVideoPipe.c_str(), PIPE_ACCESS_OUTBOUND | FILE_FLAG_OVERLAPPED, PIPE_TYPE_BYTE | PIPE_WAIT,
        1, (DWORD)std::min<size_t>((size_t)capW * capH * 4 * 2, 32 * 1024 * 1024), 0, 0, nullptr);
    if (hVideoPipe == INVALID_HANDLE_VALUE) {
        emitJsonLine("{\"type\":\"error\",\"message\":\"Falha ao criar pipe de vídeo\"}");
        timeEndPeriod(1);
        return 2;
    }

    HANDLE hAudioPipe = INVALID_HANDLE_VALUE;
    const bool wantAudio = !cfg.audioPipe.empty() && (cfg.sysAudio || cfg.micAudio);
    if (wantAudio) {
        std::wstring wAudioPipe = utf8ToWide(cfg.audioPipe);
        hAudioPipe = CreateNamedPipeW(
            wAudioPipe.c_str(), PIPE_ACCESS_OUTBOUND | FILE_FLAG_OVERLAPPED, PIPE_TYPE_BYTE | PIPE_WAIT,
            1, 512 * 1024, 0, 0, nullptr);
        if (hAudioPipe == INVALID_HANDLE_VALUE) {
            CloseHandle(hVideoPipe);
            emitJsonLine("{\"type\":\"error\",\"message\":\"Falha ao criar pipe de áudio\"}");
            timeEndPeriod(1);
            return 2;
        }
    }

    auto waitPipeConnect = [](HANDLE hPipe, std::atomic<bool>& flagRunning, DWORD timeoutMs) -> bool {
        OVERLAPPED ov{};
        ov.hEvent = CreateEventW(nullptr, TRUE, FALSE, nullptr);
        if (!ov.hEvent) return false;
        BOOL ok = ConnectNamedPipe(hPipe, &ov);
        bool connected = false;
        if (ok) {
            connected = true;
        } else {
            DWORD err = GetLastError();
            if (err == ERROR_PIPE_CONNECTED) {
                connected = true;
            } else if (err == ERROR_IO_PENDING) {
                DWORD elapsed = 0;
                while (flagRunning.load(std::memory_order_relaxed) && elapsed < timeoutMs) {
                    DWORD wr = WaitForSingleObject(ov.hEvent, 100);
                    if (wr == WAIT_OBJECT_0) {
                        DWORD dummy = 0;
                        connected = GetOverlappedResult(hPipe, &ov, &dummy, FALSE) != FALSE;
                        break;
                    }
                    elapsed += 100;
                }
                if (!connected) CancelIoEx(hPipe, &ov);
            }
        }
        CloseHandle(ov.hEvent);
        return connected;
    };

    auto writeAllOv = [](HANDLE hPipe, const void* data, size_t len, std::atomic<bool>& flagRunning) -> bool {
        const uint8_t* p = static_cast<const uint8_t*>(data);
        size_t left = len;
        while (left > 0 && flagRunning.load(std::memory_order_relaxed)) {
            OVERLAPPED ov{};
            ov.hEvent = CreateEventW(nullptr, TRUE, FALSE, nullptr);
            if (!ov.hEvent) return false;
            DWORD chunk = (DWORD)std::min<size_t>(left, 1024 * 1024);
            DWORD written = 0;
            BOOL ok = WriteFile(hPipe, p, chunk, &written, &ov);
            if (!ok) {
                DWORD err = GetLastError();
                if (err == ERROR_IO_PENDING) {
                    while (true) {
                        DWORD wr = WaitForSingleObject(ov.hEvent, 200);
                        if (wr == WAIT_OBJECT_0) {
                            ok = GetOverlappedResult(hPipe, &ov, &written, FALSE);
                            break;
                        }
                        if (!flagRunning.load(std::memory_order_relaxed)) {
                            CancelIoEx(hPipe, &ov);
                            CloseHandle(ov.hEvent);
                            return false;
                        }
                    }
                }
            }
            CloseHandle(ov.hEvent);
            if (!ok || written == 0) return false;
            p += written;
            left -= written;
        }
        return left == 0;
    };

    // Informa dimensões exatas e método ao orquestrador Kotlin para que ele inicie o FFmpeg
    {
        char readyBuf[256];
        std::snprintf(readyBuf, sizeof(readyBuf),
                      "{\"type\":\"ready\",\"width\":%d,\"height\":%d,\"method\":\"%s\"}",
                      capW, capH, method.c_str());
        emitJsonLine(readyBuf);
    }

    std::atomic<bool> running{ true };
    std::atomic<bool> paused{ false };
    std::atomic<float> sysGain{ cfg.sysGain };
    std::atomic<float> micGain{ cfg.micGain };
    std::atomic<float> sysLevel{ 0.0f };
    std::atomic<float> micLevel{ 0.0f };

    // Aguarda SOMENTE o pipe de vídeo conectar (o pipe de áudio conecta em paralelo na thread do mixer!)
    if (!waitPipeConnect(hVideoPipe, running, 15000)) {
        CloseHandle(hVideoPipe);
        if (hAudioPipe != INVALID_HANDLE_VALUE) CloseHandle(hAudioPipe);
        emitJsonLine("{\"type\":\"error\",\"message\":\"FFmpeg não conectou ao pipe de vídeo\"}");
        timeEndPeriod(1);
        return 3;
    }

    // Thread de controle via stdin (STOP / PAUSE / RESUME / VOL_SYS / VOL_MIC)
    std::thread ctrlThread([&]() {
        std::string line;
        while (std::getline(std::cin, line)) {
            if (!line.empty() && line.back() == '\r') line.pop_back();
            if (line == "STOP") {
                running.store(false);
                break;
            } else if (line == "PAUSE") {
                paused.store(true);
            } else if (line == "RESUME") {
                paused.store(false);
            } else if (line.rfind("VOL_SYS ", 0) == 0) {
                try { sysGain.store(std::clamp(std::stof(line.substr(8)), 0.0f, 2.0f)); } catch (...) {}
            } else if (line.rfind("VOL_MIC ", 0) == 0) {
                try { micGain.store(std::clamp(std::stof(line.substr(8)), 0.0f, 2.0f)); } catch (...) {}
            }
        }
        running.store(false);
    });

    // Inicia threads de áudio WASAPI + Master Mixer (conecta hAudioPipe de forma independente!)
    std::unique_ptr<WasapiCaptureStream> sysStream, micStream;
    std::thread audioMixerThread;
    if (wantAudio) {
        if (cfg.sysAudio) {
            sysStream = std::make_unique<WasapiCaptureStream>(true, cfg.sysDevice, running, paused, sysGain, sysLevel);
            sysStream->start();
        }
        if (cfg.micAudio) {
            micStream = std::make_unique<WasapiCaptureStream>(false, cfg.micDevice, running, paused, micGain, micLevel);
            micStream->start();
        }
        audioMixerThread = std::thread([&]() {
            if (!waitPipeConnect(hAudioPipe, running, 15000)) {
                return;
            }
            DWORD taskIdx = 0;
            HANDLE mmcss = AvSetMmThreadCharacteristicsW(L"Pro Audio", &taskIdx);
            LARGE_INTEGER freq{}, nextTick{};
            QueryPerformanceFrequency(&freq);
            QueryPerformanceCounter(&nextTick);
            const int64_t step10ms = freq.QuadPart / 100; // 10 ms = 480 frames @ 48 kHz
            const size_t blockSamples = 480 * 2;
            std::vector<float> sysBuf(blockSamples), micBuf(blockSamples);
            std::vector<int16_t> outPcm(blockSamples);

            while (running.load(std::memory_order_relaxed)) {
                nextTick.QuadPart += step10ms;
                LARGE_INTEGER now{};
                QueryPerformanceCounter(&now);
                int64_t waitTicks = nextTick.QuadPart - now.QuadPart;
                if (waitTicks > 0) {
                    DWORD ms = (DWORD)((waitTicks * 1000) / freq.QuadPart);
                    if (ms > 1) Sleep(ms - 1);
                    while (true) {
                        QueryPerformanceCounter(&now);
                        if (now.QuadPart >= nextTick.QuadPart) break;
                        Sleep(0);
                    }
                } else if (waitTicks < -step10ms * 10) {
                    nextTick = now;
                }

                if (paused.load(std::memory_order_relaxed)) {
                    if (sysStream) sysStream->ring().clear();
                    if (micStream) micStream->ring().clear();
                    continue;
                }

                std::fill(sysBuf.begin(), sysBuf.end(), 0.0f);
                std::fill(micBuf.begin(), micBuf.end(), 0.0f);
                if (sysStream) sysStream->ring().pop(sysBuf.data(), blockSamples);
                if (micStream) micStream->ring().pop(micBuf.data(), blockSamples);

                for (size_t i = 0; i < blockSamples; ++i) {
                    float mixed = std::clamp(sysBuf[i] + micBuf[i], -1.0f, 1.0f);
                    outPcm[i] = (int16_t)std::lrintf(mixed * 32767.0f);
                }
                if (!writeAllOv(hAudioPipe, outPcm.data(), blockSamples * sizeof(int16_t), running)) {
                    running.store(false);
                    break;
                }
            }
            if (mmcss) AvRevertMmThreadCharacteristics(mmcss);
        });
    }

    // Loop principal de captura de vídeo com pacing preciso
    const size_t frameBytes = (size_t)capW * (size_t)capH * 4;
    std::vector<uint8_t> frameBuf(frameBytes, 0);

    // Captura 1 frame inicial garantido (via GDI se DXGI ainda não tiver mudança na tela)
    if (cfg.source == "window") {
        gdi.grabWindow(targetHwnd, capW, capH, cfg.cursor, frameBuf.data());
    } else {
        if (!useDxgi || dxgi.grab(frameBuf.data(), cfg.cursor, 30) <= 0) {
            gdi.grabRect(capX, capY, capW, capH, cfg.cursor, frameBuf.data());
        }
    }

    LARGE_INTEGER freq{}, nextFrame{}, lastMetrics{};
    QueryPerformanceFrequency(&freq);
    QueryPerformanceCounter(&nextFrame);
    lastMetrics = nextFrame;

    const int targetFps = std::clamp(cfg.fps, 15, 60);
    const int64_t frameInterval = freq.QuadPart / targetFps;
    uint64_t totalFrames = 0;
    uint64_t windowFrames = 0;

    while (running.load(std::memory_order_relaxed)) {
        if (paused.load(std::memory_order_relaxed)) {
            Sleep(25);
            QueryPerformanceCounter(&nextFrame);
            lastMetrics = nextFrame;
            windowFrames = 0;
            continue;
        }

        if (cfg.source == "window") {
            gdi.grabWindow(targetHwnd, capW, capH, cfg.cursor, frameBuf.data());
        } else if (useDxgi) {
            int st = dxgi.grab(frameBuf.data(), cfg.cursor, 4);
            if (st < 0) {
                // Tentativa rápida de reinicializar DXGI; se falhar (ex. UAC/RDP), cai para GDI sem interromper o vídeo
                if (!dxgi.initForRect(capX, capY, capW, capH)) {
                    useDxgi = false;
                }
                gdi.grabRect(capX, capY, capW, capH, cfg.cursor, frameBuf.data());
            } else if (st == 0 && !dxgi.hasFrame()) {
                gdi.grabRect(capX, capY, capW, capH, cfg.cursor, frameBuf.data());
            }
        } else {
            gdi.grabRect(capX, capY, capW, capH, cfg.cursor, frameBuf.data());
        }

        if (!writeAllOv(hVideoPipe, frameBuf.data(), frameBytes, running)) {
            running.store(false);
            break;
        }
        ++totalFrames;
        ++windowFrames;

        // Pacing de precisão até o próximo frame
        nextFrame.QuadPart += frameInterval;
        LARGE_INTEGER now{};
        QueryPerformanceCounter(&now);
        int64_t remaining = nextFrame.QuadPart - now.QuadPart;
        if (remaining > 0) {
            DWORD ms = (DWORD)((remaining * 1000) / freq.QuadPart);
            if (ms > 1) Sleep(ms - 1);
            while (true) {
                QueryPerformanceCounter(&now);
                if (now.QuadPart >= nextFrame.QuadPart) break;
                Sleep(0);
            }
        } else if (remaining < -frameInterval * 4) {
            nextFrame = now;
        }

        // Emite telemetria (FPS real + medidores VU) a cada ~150 ms
        double dtMetrics = (double)(now.QuadPart - lastMetrics.QuadPart) / (double)freq.QuadPart;
        if (dtMetrics >= 0.15) {
            double fpsNow = windowFrames / dtMetrics;
            float sl = sysLevel.load(std::memory_order_relaxed);
            float ml = micLevel.load(std::memory_order_relaxed);
            sysLevel.store(sl * 0.85f, std::memory_order_relaxed);
            micLevel.store(ml * 0.85f, std::memory_order_relaxed);
            char mbuf[220];
            std::snprintf(mbuf, sizeof(mbuf),
                          "{\"type\":\"metrics\",\"fps\":%.1f,\"frames\":%llu,\"sysLevel\":%.3f,\"micLevel\":%.3f}",
                          fpsNow, (unsigned long long)totalFrames, sl, ml);
            emitJsonLine(mbuf);
            lastMetrics = now;
            windowFrames = 0;
        }
    }

    // Encerramento limpo: fecha os pipes para o FFmpeg finalizar o arquivo (trailer MP4/MKV/WebM)
    FlushFileBuffers(hVideoPipe);
    DisconnectNamedPipe(hVideoPipe);
    CloseHandle(hVideoPipe);

    if (audioMixerThread.joinable()) audioMixerThread.join();
    if (hAudioPipe != INVALID_HANDLE_VALUE) {
        FlushFileBuffers(hAudioPipe);
        DisconnectNamedPipe(hAudioPipe);
        CloseHandle(hAudioPipe);
    }
    if (sysStream) sysStream->join();
    if (micStream) micStream->join();
    if (ctrlThread.joinable()) ctrlThread.detach();

    dxgi.release();
    timeEndPeriod(1);
    return 0;
}

// ============================================================================
// Entrada CLI
// ============================================================================

int main(int argc, char** argv) {
    enableDpiAwareness();
    if (argc < 2) {
        std::fprintf(stderr, "Uso: argos-capture --list-monitors | --list-windows | --list-audio | --audio-meters | --capture ...\n");
        return 1;
    }

    std::string mode = argv[1];
    if (mode == "--list-monitors") return cmdListMonitors();
    if (mode == "--list-windows") return cmdListWindows();
    if (mode == "--list-audio") return cmdListAudio();

    CaptureArgs cfg;
    for (int i = 2; i < argc; ++i) {
        std::string a = argv[i];
        auto next = [&]() -> std::string { return (i + 1 < argc) ? std::string(argv[++i]) : ""; };
        if (a == "--source") cfg.source = next();
        else if (a == "--monitor") cfg.monitorIndex = std::stoi(next());
        else if (a == "--hwnd") cfg.hwnd = std::stoull(next());
        else if (a == "--region") {
            std::string r = next();
            std::sscanf(r.c_str(), "%d,%d,%d,%d", &cfg.rx, &cfg.ry, &cfg.rw, &cfg.rh);
        }
        else if (a == "--fps") cfg.fps = std::stoi(next());
        else if (a == "--cursor") cfg.cursor = (next() != "0");
        else if (a == "--video-pipe") cfg.videoPipe = next();
        else if (a == "--audio-pipe") cfg.audioPipe = next();
        else if (a == "--sys-audio") cfg.sysAudio = (next() != "0");
        else if (a == "--sys-device") cfg.sysDevice = next();
        else if (a == "--sys-gain") cfg.sysGain = std::stof(next());
        else if (a == "--mic-audio") cfg.micAudio = (next() != "0");
        else if (a == "--mic-device") cfg.micDevice = next();
        else if (a == "--mic-gain") cfg.micGain = std::stof(next());
    }

    if (mode == "--audio-meters") return cmdAudioMeters(cfg);
    if (mode == "--capture") return cmdCapture(cfg);

    std::fprintf(stderr, "Modo desconhecido: %s\n", mode.c_str());
    return 1;
}
