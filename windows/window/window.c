/*
 * AquaDraw.exe: starts Java, which lies in the folder "runtime", and is the window for it. What the mouse, the pen, fingers
 * and keys do goes to Frame.kt, which draws with OpenGL, or into a picture that is put on the screen where there is none.
 */
#ifndef UNICODE
#define UNICODE
#endif
#ifndef _UNICODE
#define _UNICODE
#endif
#define _WIN32_WINNT 0x0A00
#define COBJMACROS
#include <windows.h>
#include <windowsx.h>
#include <shlobj.h>
#include <shobjidl.h>
#include <shellapi.h>
#include <GL/gl.h>
#include <jni.h>
#include <math.h>
#include <stdio.h>

static HWND win; static HDC dc; static HGLRC gl; static JNIEnv *env; static jclass frame; static BOOL open = TRUE, dragging; static HCURSOR shape; static BOOL hidden;
static jmethodID onSize, onPointer, onMouse, onPan, onWheel, onKey, onTyped, onLeave, onFocus, onDrop, onTick, onEnd;
#define WAKE (WM_APP + 1)

static void check(void) { if ((*env)->ExceptionCheck(env)) { (*env)->ExceptionDescribe(env); (*env)->ExceptionClear(env); } }
static jstring str(const wchar_t *s) { return (*env)->NewString(env, (const jchar *) s, (jsize) wcslen(s)); }
static wchar_t *wide(jstring s) { jsize n = (*env)->GetStringLength(env, s); wchar_t *w = calloc(n + 1, sizeof(wchar_t)); (*env)->GetStringRegion(env, s, 0, n, (jchar *) w); return w; }
static int meta(void) { return (GetKeyState(VK_SHIFT) < 0 ? 1 : 0) | (GetKeyState(VK_MENU) < 0 ? 2 : 0) | (GetKeyState(VK_CONTROL) < 0 ? 4096 : 0); }
static LONGLONG nanos(LONGLONG count) { static LARGE_INTEGER f; if (!f.QuadPart) QueryPerformanceFrequency(&f); return count / f.QuadPart * 1000000000LL + count % f.QuadPart * 1000000000LL / f.QuadPart; }
static LONGLONG now(void) { LARGE_INTEGER c; QueryPerformanceCounter(&c); return nanos(c.QuadPart); }

/* ---- pens and fingers ---- */

/* Pens know more precisely where they are than the screen has pixels. */
static void place(const POINTER_INFO *p, float *x, float *y) {
    static HANDLE last; static RECT dev, dis; static BOOL ok;
    if (p->sourceDevice != last) { last = p->sourceDevice; ok = GetPointerDeviceRects(last, &dev, &dis) && dev.right > dev.left && dev.bottom > dev.top; }
    POINT o = {0, 0}; ClientToScreen(win, &o); float px = (float) p->ptPixelLocation.x, py = (float) p->ptPixelLocation.y;
    if (ok) { float hx = dis.left + (p->ptHimetricLocation.x - dev.left) * (float) (dis.right - dis.left) / (dev.right - dev.left), hy = dis.top + (p->ptHimetricLocation.y - dev.top) * (float) (dis.bottom - dis.top) / (dev.bottom - dev.top); if (fabsf(hx - px) < 2.5f && fabsf(hy - py) < 2.5f) { px = hx; py = hy; } }
    *x = px - o.x; *y = py - o.y;
}

/* action: 0 down, 1 up, 2 moves, 3 taken away, 7 above the glass, 10 gone; samples: x, y, pressure, tilt, direction */
static void pointer(int action, UINT32 id) {
    POINTER_INPUT_TYPE type; if (!GetPointerType(id, &type)) return; float d[64 * 5]; jlong t[64]; int n = 0, tool = 1, buttons = 0;
    if (type == PT_PEN) {
        static POINTER_PEN_INFO h[64]; UINT32 c = 64; tool = 2; if (!GetPointerPenInfoHistory(id, &c, h)) { c = 1; if (!GetPointerPenInfo(id, h)) return; } if (c > 64) c = 64;
        for (int i = (int) c - 1; i >= 0; i--) {
            POINTER_PEN_INFO *p = h + i; float *q = d + n * 5; place(&p->pointerInfo, q, q + 1); q[2] = p->penMask & PEN_MASK_PRESSURE ? p->pressure / 1024.f : p->pointerInfo.pointerFlags & POINTER_FLAG_INCONTACT ? .55f : 0;
            float a = 0, b = 0; if (p->penMask & (PEN_MASK_TILT_X | PEN_MASK_TILT_Y)) { a = tanf(fmaxf(-80, fminf(80, (float) p->tiltX)) * 0.0174533f); b = tanf(fmaxf(-80, fminf(80, (float) p->tiltY)) * 0.0174533f); } q[3] = atanf(hypotf(a, b)); q[4] = a == 0 && b == 0 ? 0 : atan2f(a, -b); t[n++] = nanos((LONGLONG) p->pointerInfo.PerformanceCount);
        }
        if (h[0].penFlags & (PEN_FLAG_INVERTED | PEN_FLAG_ERASER)) tool = 4; if (h[0].penFlags & PEN_FLAG_BARREL) buttons = 32;
    } else {
        POINTER_INFO p; if (!GetPointerInfo(id, &p)) return; place(&p, d, d + 1); d[2] = 1; d[3] = d[4] = 0; t[0] = nanos((LONGLONG) p.PerformanceCount); n = 1;
        if (type == PT_TOUCH) { POINTER_TOUCH_INFO i; if (GetPointerTouchInfo(id, &i) && i.touchMask & TOUCH_MASK_PRESSURE) d[2] = i.pressure / 1024.f; }
    }
    jfloatArray a = (*env)->NewFloatArray(env, n * 5); (*env)->SetFloatArrayRegion(env, a, 0, n * 5, d); jlongArray b = (*env)->NewLongArray(env, n); (*env)->SetLongArrayRegion(env, b, 0, n, t);
    (*env)->CallStaticVoidMethod(env, frame, onPointer, action, (jint) id, tool, a, b, buttons, meta()); (*env)->DeleteLocalRef(env, a); (*env)->DeleteLocalRef(env, b); check();
}

/* ---- the mouse ---- */

/* Windows leaves out most of a quick movement; here it is asked for all of it, so that lines stay round. */
static void mouse(int action, LPARAM lp) {
    static DWORD lastTime; float d[64 * 2]; jlong t[64]; int n = 0; int x = GET_X_LPARAM(lp), y = GET_Y_LPARAM(lp); LONGLONG at = now(); DWORD time = GetMessageTime();
    if (action == 2) {
        MOUSEMOVEPOINT in = {0}, out[64]; POINT o = {x, y}; ClientToScreen(win, &o); in.x = o.x & 0xFFFF; in.y = o.y & 0xFFFF; in.time = time; int c = GetMouseMovePointsEx(sizeof in, &in, out, 64, GMMP_USE_DISPLAY_POINTS); POINT z = {0, 0}; ClientToScreen(win, &z);
        for (int i = (c > 0 ? c : 0) - 1; i > 0; i--) { int px = out[i].x > 32767 ? out[i].x - 65536 : out[i].x, py = out[i].y > 32767 ? out[i].y - 65536 : out[i].y; DWORD age = time - out[i].time; if ((int) (out[i].time - lastTime) <= 0 || age > 200) continue; d[n * 2] = (float) (px - z.x); d[n * 2 + 1] = (float) (py - z.y); t[n++] = at - age * 1000000LL; }
    }
    if (n > 63) n = 63; d[n * 2] = (float) x; d[n * 2 + 1] = (float) y; t[n++] = at; lastTime = time;
    jfloatArray a = (*env)->NewFloatArray(env, n * 2); (*env)->SetFloatArrayRegion(env, a, 0, n * 2, d); jlongArray b = (*env)->NewLongArray(env, n); (*env)->SetLongArrayRegion(env, b, 0, n, t);
    (*env)->CallStaticVoidMethod(env, frame, onMouse, action, a, b, meta()); (*env)->DeleteLocalRef(env, a); (*env)->DeleteLocalRef(env, b); check();
}
static void pan(int what, LPARAM lp) { (*env)->CallStaticVoidMethod(env, frame, onPan, what, (jfloat) GET_X_LPARAM(lp), (jfloat) GET_Y_LPARAM(lp)); check(); }

static void size(void) { RECT r; GetClientRect(win, &r); if (r.right > 0 && r.bottom > 0) { (*env)->CallStaticVoidMethod(env, frame, onSize, (jint) r.right, (jint) r.bottom, (jint) GetDpiForWindow(win)); check(); } }
static void tick(void) { (*env)->CallStaticVoidMethod(env, frame, onTick); check(); }

static LRESULT CALLBACK proc(HWND w, UINT m, WPARAM a, LPARAM b) {
    static int held;   /* which mouse button is down: 1 left, 2 the others */
    if (!env || !frame || w != win) return DefWindowProcW(w, m, a, b);
    switch (m) {
        case WM_POINTERDOWN: SetFocus(w); pointer(0, GET_POINTERID_WPARAM(a)); return 0;
        case WM_POINTERUPDATE: { UINT32 id = GET_POINTERID_WPARAM(a); POINTER_INFO p; if (GetPointerInfo(id, &p)) pointer(p.pointerFlags & POINTER_FLAG_INCONTACT ? 2 : 7, id); return 0; }
        case WM_POINTERUP: pointer(GET_POINTERID_WPARAM(a) && IS_POINTER_CANCELED_WPARAM(a) ? 3 : 1, GET_POINTERID_WPARAM(a)); return 0;
        case WM_POINTERCAPTURECHANGED: pointer(3, GET_POINTERID_WPARAM(a)); return 0;
        case WM_POINTERLEAVE: (*env)->CallStaticVoidMethod(env, frame, onLeave); check(); return 0;
        case 0x02CC: return 0x00000001 | 0x00000008 | 0x00000010 | 0x00000100 | 0x00000200 | 0x00010000;   /* a pen draws at once, without waiting for gestures */
        case WM_LBUTTONDOWN: SetFocus(w); if (!held) { held = 1; SetCapture(w); mouse(0, b); } return 0;
        case WM_LBUTTONUP: if (held == 1) { held = 0; mouse(1, b); ReleaseCapture(); } return 0;
        case WM_RBUTTONDOWN: case WM_MBUTTONDOWN: if (!held) { held = 2; SetCapture(w); pan(0, b); } return 0;
        case WM_RBUTTONUP: case WM_MBUTTONUP: if (held == 2) { held = 0; pan(1, b); ReleaseCapture(); } return 0;
        case WM_CAPTURECHANGED: if (held == 1) { held = 0; POINT p; GetCursorPos(&p); ScreenToClient(w, &p); mouse(3, MAKELPARAM(p.x, p.y)); } else if (held == 2) { held = 0; pan(1, 0); } return 0;
        case WM_MOUSEMOVE: { TRACKMOUSEEVENT t = {sizeof t, TME_LEAVE, w, 0}; TrackMouseEvent(&t); if (held == 2) pan(2, b); else mouse(held ? 2 : 7, b); return 0; }
        case WM_MOUSELEAVE: (*env)->CallStaticVoidMethod(env, frame, onLeave); check(); return 0;
        case WM_MOUSEWHEEL: case WM_MOUSEHWHEEL: { POINT p = {GET_X_LPARAM(b), GET_Y_LPARAM(b)}; ScreenToClient(w, &p); float d = GET_WHEEL_DELTA_WPARAM(a) / 120.f; (*env)->CallStaticVoidMethod(env, frame, onWheel, (jfloat) p.x, (jfloat) p.y, m == WM_MOUSEWHEEL ? d : 0.f, m == WM_MOUSEHWHEEL ? d : 0.f, meta()); check(); return 0; }
        case WM_KEYDOWN: case WM_KEYUP: { jboolean used = (*env)->CallStaticBooleanMethod(env, frame, onKey, m == WM_KEYDOWN, (jint) a, meta()); check(); if (used) return 0; break; }
        case WM_CHAR: (*env)->CallStaticVoidMethod(env, frame, onTyped, (jint) a); check(); return 0;
        case WM_SETCURSOR: if (LOWORD(b) == HTCLIENT) { SetCursor(hidden ? NULL : shape); return TRUE; } break;
        case WM_SIZE: if (a != SIZE_MINIMIZED) { size(); if (dragging) tick(); } else { (*env)->CallStaticVoidMethod(env, frame, onFocus, JNI_FALSE, JNI_TRUE); check(); } return 0;
        case WM_DPICHANGED: { RECT *r = (RECT *) b; SetWindowPos(w, NULL, r->left, r->top, r->right - r->left, r->bottom - r->top, SWP_NOZORDER | SWP_NOACTIVATE); return 0; }
        case WM_ACTIVATE: (*env)->CallStaticVoidMethod(env, frame, onFocus, LOWORD(a) != WA_INACTIVE, JNI_FALSE); check(); break;
        /* while it is being moved or resized, Windows doesn't come back to us */
        case WM_ENTERSIZEMOVE: dragging = TRUE; SetTimer(w, 1, 15, NULL); return 0; case WM_EXITSIZEMOVE: dragging = FALSE; KillTimer(w, 1); return 0; case WM_TIMER: if (dragging) tick(); return 0;
        case WM_ERASEBKGND: return 1;
        case WM_PAINT: ValidateRect(w, NULL); size(); return 0;
        case WM_GETMINMAXINFO: { MINMAXINFO *i = (MINMAXINFO *) b; int d = GetDpiForWindow(w); i->ptMinTrackSize.x = 420 * d / 96; i->ptMinTrackSize.y = 480 * d / 96; return 0; }
        case WM_DROPFILES: { HDROP h = (HDROP) a; UINT n = DragQueryFileW(h, 0xFFFFFFFF, NULL, 0); jobjectArray l = (*env)->NewObjectArray(env, n, (*env)->FindClass(env, "java/lang/String"), NULL); for (UINT i = 0; i < n; i++) { wchar_t s[4096]; DragQueryFileW(h, i, s, 4096); (*env)->SetObjectArrayElement(env, l, i, str(s)); } DragFinish(h); (*env)->CallStaticVoidMethod(env, frame, onDrop, l); check(); return 0; }
        case WM_CLOSE: open = FALSE; ShowWindow(w, SW_HIDE); return 0;
        case WM_ENDSESSION: if (a) { (*env)->CallStaticVoidMethod(env, frame, onEnd); check(); } return 0;
        case WAKE: return 0;
    }
    return DefWindowProcW(w, m, a, b);
}

/* ---- what Frame.kt asks for ---- */

static BOOL start(void) {
    PIXELFORMATDESCRIPTOR p = {sizeof p, 1, PFD_DRAW_TO_WINDOW | PFD_SUPPORT_OPENGL | PFD_DOUBLEBUFFER, PFD_TYPE_RGBA, 32, 0}; p.cStencilBits = 8; int f = ChoosePixelFormat(dc, &p); if (!f || !SetPixelFormat(dc, f, &p)) return FALSE; gl = wglCreateContext(dc); if (!gl) return FALSE;
    if (!wglMakeCurrent(dc, gl)) { wglDeleteContext(gl); gl = NULL; return FALSE; } const char *r = (const char *) glGetString(GL_RENDERER), *v = (const char *) glGetString(GL_VERSION); fprintf(stderr, "OpenGL %s, %s\n", v ? v : "?", r ? r : "?");
    if (!r || strstr(r, "GDI Generic") || !v || atof(v) < 3) { wglMakeCurrent(NULL, NULL); wglDeleteContext(gl); gl = NULL; return FALSE; } BOOL (WINAPI *every)(int) = (void *) wglGetProcAddress("wglSwapIntervalEXT"); if (every) every(1); return TRUE;
}
static HWND sign;   /* shown while the first start gets everything ready */
static jboolean JNICALL nOpen(JNIEnv *e, jclass c, jstring title, jintArray at, jboolean hard) {
    jint r[5]; (*e)->GetIntArrayRegion(e, at, 0, 5, r); wchar_t *t = wide(title); HINSTANCE me = GetModuleHandleW(NULL); WNDCLASSEXW k = {sizeof k, CS_OWNDC | CS_HREDRAW | CS_VREDRAW, proc, 0, 0, me, LoadIconW(me, L"AQUA"), NULL, NULL, NULL, L"AquaDraw", LoadIconW(me, L"AQUA")}; RegisterClassExW(&k); shape = LoadCursorW(NULL, IDC_ARROW);
    int x = r[0], y = r[1], w = r[2], h = r[3]; RECT q = {x, y, x + w, y + h}; if (w <= 0 || !MonitorFromRect(&q, MONITOR_DEFAULTTONULL)) { RECT a; SystemParametersInfoW(SPI_GETWORKAREA, 0, &a, 0); w = min(a.right - a.left, (int) (1360 * GetDpiForSystem() / 96)); h = min(a.bottom - a.top, (int) (880 * GetDpiForSystem() / 96)); x = a.left + (a.right - a.left - w) / 2; y = a.top + (a.bottom - a.top - h) / 2; }
    win = CreateWindowExW(WS_EX_ACCEPTFILES, L"AquaDraw", t, WS_OVERLAPPEDWINDOW, x, y, w, h, NULL, NULL, me, NULL); free(t); if (!win) return JNI_FALSE; dc = GetDC(win); SetPropW(win, L"MicrosoftTabletPenServiceProperty", (HANDLE) (ULONG_PTR) 0x00010119); jboolean ok = hard && start(); size(); ShowWindow(win, r[4] ? SW_SHOWMAXIMIZED : SW_SHOW); if (sign) { DestroyWindow(sign); sign = NULL; SetForegroundWindow(win); } return ok;
}
static jboolean JNICALL nPump(JNIEnv *e, jclass c, jint ms) { MSG m; if (ms > 0) MsgWaitForMultipleObjectsEx(0, NULL, ms, QS_ALLINPUT, MWMO_INPUTAVAILABLE); while (open && PeekMessageW(&m, NULL, 0, 0, PM_REMOVE)) { if (m.message == WM_QUIT) open = FALSE; TranslateMessage(&m); DispatchMessageW(&m); } return open; }
static void JNICALL nWake(JNIEnv *e, jclass c) { if (win) PostMessageW(win, WAKE, 0, 0); }
static void JNICALL nSwap(JNIEnv *e, jclass c) { SwapBuffers(dc); }
static void JNICALL nBlit(JNIEnv *e, jclass c, jlong px, jint w, jint h) { BITMAPINFO i = {{sizeof(BITMAPINFOHEADER), w, -h, 1, 32, BI_RGB}}; SetDIBitsToDevice(dc, 0, 0, w, h, 0, 0, 0, h, (void *) (intptr_t) px, &i, DIB_RGB_COLORS); GdiFlush(); }
static void JNICALL nCursor(JNIEnv *e, jclass c, jint t) { hidden = t == 0; shape = LoadCursorW(NULL, t == 1008 ? IDC_IBEAM : t == 1002 ? IDC_HAND : t == 1007 ? IDC_CROSS : IDC_ARROW); POINT p; RECT r; GetCursorPos(&p); ScreenToClient(win, &p); GetClientRect(win, &r); if (PtInRect(&r, p)) SetCursor(hidden ? NULL : shape); }
static void JNICALL nMinimize(JNIEnv *e, jclass c) { ShowWindow(win, SW_MINIMIZE); }
static void JNICALL nFull(JNIEnv *e, jclass c) {
    static WINDOWPLACEMENT was = {sizeof was}; DWORD s = GetWindowLongW(win, GWL_STYLE); if (s & WS_OVERLAPPEDWINDOW) { MONITORINFO m = {sizeof m}; GetWindowPlacement(win, &was); GetMonitorInfoW(MonitorFromWindow(win, MONITOR_DEFAULTTOPRIMARY), &m); SetWindowLongW(win, GWL_STYLE, s & ~WS_OVERLAPPEDWINDOW); SetWindowPos(win, HWND_TOP, m.rcMonitor.left, m.rcMonitor.top, m.rcMonitor.right - m.rcMonitor.left, m.rcMonitor.bottom - m.rcMonitor.top, SWP_NOOWNERZORDER | SWP_FRAMECHANGED); }
    else { SetWindowLongW(win, GWL_STYLE, s | WS_OVERLAPPEDWINDOW); SetWindowPlacement(win, &was); SetWindowPos(win, NULL, 0, 0, 0, 0, SWP_NOMOVE | SWP_NOSIZE | SWP_NOZORDER | SWP_NOOWNERZORDER | SWP_FRAMECHANGED); }
}
static jintArray JNICALL nPlace(JNIEnv *e, jclass c) { WINDOWPLACEMENT p = {sizeof p}; GetWindowPlacement(win, &p); RECT r = p.rcNormalPosition; jint v[5] = {r.left, r.top, r.right - r.left, r.bottom - r.top, p.showCmd == SW_SHOWMAXIMIZED}; jintArray a = (*e)->NewIntArray(e, 5); (*e)->SetIntArrayRegion(e, a, 0, 5, v); return a; }
static void JNICALL nCopy(JNIEnv *e, jclass c, jstring s) { wchar_t *w = wide(s); size_t n = (wcslen(w) + 1) * 2; if (OpenClipboard(win)) { EmptyClipboard(); HGLOBAL g = GlobalAlloc(GMEM_MOVEABLE, n); memcpy(GlobalLock(g), w, n); GlobalUnlock(g); SetClipboardData(CF_UNICODETEXT, g); CloseClipboard(); } free(w); }
static jstring JNICALL nPaste(JNIEnv *e, jclass c) { jstring r = NULL; if (OpenClipboard(win)) { HANDLE h = GetClipboardData(CF_UNICODETEXT); if (h) { wchar_t *w = GlobalLock(h); if (w) { r = str(w); GlobalUnlock(h); } } CloseClipboard(); } return r; }
static void JNICALL nShow(JNIEnv *e, jclass c, jstring s) { wchar_t *w = wide(s); LPITEMIDLIST l = ILCreateFromPathW(w); if (l) { if (FAILED(SHOpenFolderAndSelectItems(l, 0, NULL, 0))) ShellExecuteW(win, L"open", w, NULL, NULL, SW_SHOWNORMAL); ILFree(l); } free(w); }
static void JNICALL nTell(JNIEnv *e, jclass c, jstring s) { wchar_t *w = wide(s); MessageBoxW(win, w, L"AquaDraw", MB_OK | MB_ICONINFORMATION); free(w); }
/* 0 pictures, 1 downloads, 2 where programs keep what belongs to a user */
static jstring JNICALL nFolder(JNIEnv *e, jclass c, jint i) { PWSTR w = NULL; const KNOWNFOLDERID *id = i == 0 ? &FOLDERID_Pictures : i == 1 ? &FOLDERID_Downloads : &FOLDERID_RoamingAppData; jstring r = NULL; if (SUCCEEDED(SHGetKnownFolderPath(id, 0, NULL, &w))) r = str(w); if (w) CoTaskMemFree(w); return r; }
static jlong JNICALL nMemory(JNIEnv *e, jclass c) { MEMORYSTATUSEX m = {sizeof m}; GlobalMemoryStatusEx(&m); return (jlong) m.ullTotalPhys; }
static jobjectArray JNICALL nPick(JNIEnv *e, jclass c, jboolean pictures, jboolean many) {
    IFileOpenDialog *d; jobjectArray r = NULL; if (FAILED(CoCreateInstance(&CLSID_FileOpenDialog, NULL, CLSCTX_ALL, &IID_IFileOpenDialog, (void **) &d))) return NULL;
    COMDLG_FILTERSPEC p[] = {{L"Pictures", L"*.png;*.jpg;*.jpeg;*.webp;*.gif;*.bmp;*.ico"}, {L"All files", L"*.*"}}, f[] = {{L"Fonts", L"*.ttf;*.otf;*.zip"}, {L"All files", L"*.*"}}; IFileOpenDialog_SetFileTypes(d, 2, pictures ? p : f); FILEOPENDIALOGOPTIONS o; IFileOpenDialog_GetOptions(d, &o); IFileOpenDialog_SetOptions(d, o | FOS_FORCEFILESYSTEM | (many ? FOS_ALLOWMULTISELECT : 0));
    if (SUCCEEDED(IFileOpenDialog_Show(d, win))) { IShellItemArray *l; if (SUCCEEDED(IFileOpenDialog_GetResults(d, &l))) { DWORD n = 0; IShellItemArray_GetCount(l, &n); r = (*e)->NewObjectArray(e, n, (*e)->FindClass(e, "java/lang/String"), NULL); for (DWORD i = 0; i < n; i++) { IShellItem *s; PWSTR w; if (SUCCEEDED(IShellItemArray_GetItemAt(l, i, &s))) { if (SUCCEEDED(IShellItem_GetDisplayName(s, SIGDN_FILESYSPATH, &w))) { (*e)->SetObjectArrayElement(e, r, i, str(w)); CoTaskMemFree(w); } IShellItem_Release(s); } } IShellItemArray_Release(l); } }
    IFileOpenDialog_Release(d); return r;
}

/* ---- the beginning ---- */

static int sorry(const wchar_t *s) { MessageBoxW(NULL, s, L"AquaDraw", MB_OK | MB_ICONERROR); return 1; }

/* A small sign for the first start, which takes a few seconds longer. */
static int done;
static LRESULT CALLBACK signs(HWND w, UINT m, WPARAM a, LPARAM b) {
    if (m == WM_PAINT) {
        PAINTSTRUCT p; HDC d = BeginPaint(w, &p); RECT r; GetClientRect(w, &r); int u = r.bottom / 12; HDC c = CreateCompatibleDC(d); HBITMAP pic = CreateCompatibleBitmap(d, r.right, r.bottom), old = SelectObject(c, pic);
        TRIVERTEX v[2] = {{0, 0, 0xF400, 0xFB00, 0xFF00, 0}, {r.right, r.bottom, 0xC600, 0xE700, 0xF900, 0}}; GRADIENT_RECT g = {0, 1}; GradientFill(c, v, 2, &g, 1, GRADIENT_FILL_RECT_V);
        int i = u * 5; HICON icon = LoadImageW(GetModuleHandleW(NULL), L"AQUA", IMAGE_ICON, i, i, 0); DrawIconEx(c, (r.right - i) / 2, u, icon, i, i, 0, NULL, DI_NORMAL); DestroyIcon(icon);
        HFONT f = CreateFontW(-u * 5 / 4, 0, 0, 0, FW_SEMIBOLD, 0, 0, 0, DEFAULT_CHARSET, 0, 0, CLEARTYPE_QUALITY, 0, L"Segoe UI"), of = SelectObject(c, f); SetBkMode(c, TRANSPARENT); SetTextColor(c, RGB(12, 62, 96)); RECT t = {0, u * 6 + u / 3, r.right, u * 9}; DrawTextW(c, L"AquaDraw is getting ready, only this once", -1, &t, DT_CENTER | DT_SINGLELINE | DT_NOPREFIX); SelectObject(c, of); DeleteObject(f);
        SelectObject(c, GetStockObject(NULL_PEN)); int x0 = u * 3, x1 = r.right - u * 3, y = u * 9 + u / 3, h = u * 3 / 4 | 1; HBRUSH back = CreateSolidBrush(RGB(166, 206, 230)), full = CreateSolidBrush(RGB(43, 166, 240)), ob = SelectObject(c, back); RoundRect(c, x0, y, x1, y + h, h, h); SelectObject(c, full); RoundRect(c, x0, y, x0 + max(h, (x1 - x0) * done / 100), y + h, h, h); SelectObject(c, ob); DeleteObject(back); DeleteObject(full);
        BitBlt(d, 0, 0, r.right, r.bottom, c, 0, 0, SRCCOPY); SelectObject(c, old); DeleteObject(pic); DeleteDC(c); EndPaint(w, &p); return 0;
    }
    return m == WM_ERASEBKGND ? 1 : m == WM_CLOSE ? 0 : DefWindowProcW(w, m, a, b);
}
static void tell(int percent) { if (!sign) return; if (percent > done) { done = percent; InvalidateRect(sign, NULL, FALSE); } MSG m; while (PeekMessageW(&m, NULL, 0, 0, PM_REMOVE)) { TranslateMessage(&m); DispatchMessageW(&m); } }

BOOL unpack(const BYTE *p, size_t n, const wchar_t *dir, void (*tell)(int)); void sweep(const wchar_t *dir);

/* Nothing of the parts is missing, as far as can be seen at a glance. */
static BOOL whole(const wchar_t *dir) { wchar_t p[4200]; swprintf(p, 4200, L"%ls\\runtime\\bin\\server\\jvm.dll", dir); if (GetFileAttributesW(p) == INVALID_FILE_ATTRIBUTES) return FALSE; swprintf(p, 4200, L"%ls\\lib\\skija.dll", dir); return GetFileAttributesW(p) != INVALID_FILE_ATTRIBUTES; }

/* The folder with Java and the libraries, which this file brings along. It is made if it is not there yet. */
static BOOL parts(HINSTANCE me, wchar_t *dir, size_t max) {
    HRSRC r = FindResourceW(NULL, L"PARTS", MAKEINTRESOURCEW(10)); const BYTE *p = r ? LockResource(LoadResource(NULL, r)) : NULL; if (!p) return FALSE; size_t n = SizeofResource(NULL, r);
    PWSTR local = NULL; if (FAILED(SHGetKnownFolderPath(&FOLDERID_LocalAppData, KF_FLAG_CREATE, NULL, &local))) return FALSE; wchar_t base[4096], path[4200], fresh[4200]; swprintf(base, 4096, L"%ls\\AquaDraw", local); CoTaskMemFree(local); CreateDirectoryW(base, NULL);
    /* the same parts, the same folder: a new version of the app needs a new one only if Java or a library has changed */
    swprintf(dir, max, L"%ls\\parts-%02x%02x%02x%02x", base, p[3], p[2], p[1], p[0]); if (whole(dir)) return TRUE;
    sweep(dir);   /* somebody has cleaned up in there */
    done = 0; WNDCLASSW c = {0, signs, 0, 0, me, LoadIconW(me, L"AQUA"), LoadCursorW(NULL, IDC_APPSTARTING), NULL, NULL, L"AquaDrawSign"}; RegisterClassW(&c); int k = GetDpiForSystem(), w = 380 * k / 96, h = 168 * k / 96;
    if (!sign) sign = CreateWindowExW(0, L"AquaDrawSign", L"AquaDraw", WS_POPUP, (GetSystemMetrics(SM_CXSCREEN) - w) / 2, (GetSystemMetrics(SM_CYSCREEN) - h) / 2, w, h, NULL, NULL, me, NULL); if (sign) { SetWindowRgn(sign, CreateRoundRectRgn(0, 0, w + 1, h + 1, h / 6, h / 6), FALSE); ShowWindow(sign, SW_SHOW); } tell(1);
    /* under another name first, so that a start that was interrupted leaves nothing half finished */
    swprintf(fresh, 4200, L"%ls\\new-%lu", base, GetCurrentProcessId()); BOOL ok = unpack(p, n, fresh, tell);
    if (ok) {
        /* Java starts faster after it has prepared its own classes; without that it works as well */
        swprintf(path, 4200, L"\"%ls\\runtime\\bin\\java.exe\" -Xshare:dump -Xlog:disable -Xlog:all=off", fresh); STARTUPINFOW si = {sizeof si}; PROCESS_INFORMATION pi;
        if (CreateProcessW(NULL, path, NULL, NULL, FALSE, CREATE_NO_WINDOW, NULL, NULL, &si, &pi)) { for (int i = 0; i < 400 && WaitForSingleObject(pi.hProcess, 50) == WAIT_TIMEOUT; i++) tell(min(99, 85 + i / 4)); CloseHandle(pi.hThread); CloseHandle(pi.hProcess); }
        ok = FALSE; for (int i = 0; i < 40 && !ok; i++) { ok = MoveFileW(fresh, dir) || whole(dir); if (!ok) { Sleep(100); tell(99); } }   /* a virus scanner may still be looking at them */
        if (!ok && whole(fresh)) { swprintf(dir, max, L"%ls", fresh); ok = TRUE; }
    }
    if (!ok) sweep(fresh);
    else {
        /* parts of older versions are not needed any more */
        WIN32_FIND_DATAW f; swprintf(path, 4200, L"%ls\\*", base); HANDLE l = FindFirstFileW(path, &f); wchar_t *mine = wcsrchr(dir, L'\\') + 1; if (l != INVALID_HANDLE_VALUE) { do if ((!wcsncmp(f.cFileName, L"parts-", 6) || !wcsncmp(f.cFileName, L"new-", 4)) && _wcsicmp(f.cFileName, mine)) { swprintf(path, 4200, L"%ls\\%ls", base, f.cFileName); sweep(path); } while (FindNextFileW(l, &f)); FindClose(l); }
    }
    tell(100); return ok;
}

int WINAPI wWinMain(HINSTANCE me, HINSTANCE no, LPWSTR line, int show) {
    HANDLE one = CreateMutexW(NULL, FALSE, L"Local\\AquaDraw.wavecurve"); if (one && GetLastError() == ERROR_ALREADY_EXISTS && !wcsstr(line, L"--test")) { if (FindWindowW(L"AquaDrawSign", NULL)) return 0; HWND w = FindWindowW(L"AquaDraw", NULL); if (w) { if (IsIconic(w)) ShowWindow(w, SW_RESTORE); SetForegroundWindow(w); return 0; } }
    wchar_t self[4096], dir[4096], path[4200]; GetModuleFileNameW(NULL, self, 4096); CoInitializeEx(NULL, COINIT_APARTMENTTHREADED);
    /* where everything of the user lies, and next to it a file with what went wrong */
    PWSTR roam = NULL; wchar_t home[4096]; SHGetKnownFolderPath(&FOLDERID_RoamingAppData, KF_FLAG_CREATE, NULL, &roam); swprintf(home, 4096, L"%ls\\AquaDraw", roam ? roam : L"."); CreateDirectoryW(home, NULL); if (!wcsstr(line, L"--test")) { swprintf(path, 4200, L"%ls\\log.txt", home); _wfreopen(path, L"w", stderr); setvbuf(stderr, NULL, _IONBF, 0); }
    /* if Java does not want to start from there, everything is laid down once more */
    HMODULE jvm = NULL; for (int i = 0; i < 2 && !jvm; i++) {
        if (i) sweep(dir);
        if (!parts(me, dir, 4096)) break;
        SetCurrentDirectoryW(dir); swprintf(path, 4200, L"%ls\\runtime\\bin", dir); SetDllDirectoryW(path); swprintf(path, 4200, L"%ls\\runtime\\bin\\server\\jvm.dll", dir); jvm = LoadLibraryExW(path, NULL, LOAD_WITH_ALTERED_SEARCH_PATH); if (!jvm) SetCurrentDirectoryW(home);
    }
    if (!jvm) { if (sign) DestroyWindow(sign); return sorry(L"AquaDraw could not get ready. It needs about 200 MB of free space for that, and AquaDraw.exe has to be complete: please download it again if this message comes back."); }
    jint (JNICALL *make)(JavaVM **, void **, void *) = (void *) GetProcAddress(jvm, "JNI_CreateJavaVM"); static char arch[13000], cp[13000], a8[12500]; WideCharToMultiByte(CP_ACP, 0, dir, -1, a8, sizeof a8, NULL, NULL); snprintf(arch, sizeof arch, "-XX:SharedArchiveFile=%s\\start.jsa", a8);
    /* the app itself is not laid down anywhere: this file is also an archive, from which Java reads it */
    WideCharToMultiByte(CP_ACP, 0, self, -1, a8, sizeof a8, NULL, NULL); snprintf(cp, sizeof cp, "-Djava.class.path=%s", a8);
    JavaVMOption o[] = {{cp}, {"-Dskija.library.path=lib"}, {"-Djava.library.path=lib"}, {"-XX:MaxRAMPercentage=40"}, {"-XX:+ExplicitGCInvokesConcurrent"}, {"-XX:MaxGCPauseMillis=20"}, {"-Xss2m"}, {"-Dfile.encoding=UTF-8"}, {"-Xlog:disable"}, {"-Xlog:all=error:stderr"}, {"-XX:+AutoCreateSharedArchive"}, {arch}};
    JavaVMInitArgs args = {JNI_VERSION_10, sizeof o / sizeof *o, o, JNI_TRUE}; JavaVM *vm; int code = make ? make(&vm, (void **) &env, &args) : -1; if (code) { wchar_t s[200]; swprintf(s, 200, L"Java could not be started (%d). There may be too little memory free.", code); return sorry(s); }
    jclass c = (*env)->FindClass(env, "com/wavecurve/draw/Frame"); if (!c) { check(); return sorry(L"AquaDraw.exe is not complete. Please download it again."); } frame = (*env)->NewGlobalRef(env, c);
#define M(v, n, s) v = (*env)->GetStaticMethodID(env, frame, n, s); if (!v) { check(); return sorry(L"AquaDraw.exe is not complete. Please download it again."); }
    M(onSize, "size", "(III)V") M(onPointer, "pointer", "(III[F[JII)V") M(onMouse, "mouse", "(I[F[JI)V") M(onPan, "pan", "(IFF)V") M(onWheel, "wheel", "(FFFFI)V") M(onKey, "key", "(ZII)Z") M(onTyped, "typed", "(I)V") M(onLeave, "leave", "()V") M(onFocus, "focus", "(ZZ)V") M(onDrop, "drop", "([Ljava/lang/String;)V") M(onTick, "tick", "()V") M(onEnd, "end", "()V")
    JNINativeMethod n[] = {{"open", "(Ljava/lang/String;[IZ)Z", nOpen}, {"pump", "(I)Z", nPump}, {"wake", "()V", nWake}, {"swap", "()V", nSwap}, {"blit", "(JII)V", nBlit}, {"cursor", "(I)V", nCursor}, {"minimize", "()V", nMinimize}, {"full", "()V", nFull}, {"place", "()[I", nPlace}, {"copy", "(Ljava/lang/String;)V", nCopy}, {"paste", "()Ljava/lang/String;", nPaste}, {"show", "(Ljava/lang/String;)V", nShow}, {"tell", "(Ljava/lang/String;)V", nTell}, {"folder", "(I)Ljava/lang/String;", nFolder}, {"memory", "()J", nMemory}, {"pick", "(ZZ)[Ljava/lang/String;", nPick}};
    if ((*env)->RegisterNatives(env, frame, n, sizeof n / sizeof *n)) { check(); return sorry(L"AquaDraw.exe is not complete. Please download it again."); }
    jmethodID go = (*env)->GetStaticMethodID(env, frame, "main", "(Ljava/lang/String;)V"); (*env)->CallStaticVoidMethod(env, frame, go, str(line)); int bad = (*env)->ExceptionCheck(env); check(); if (gl) { wglMakeCurrent(NULL, NULL); wglDeleteContext(gl); } if (win) { HWND w = win; win = NULL; DestroyWindow(w); } if (bad) sorry(L"AquaDraw could not start. The file log.txt in %APPDATA%\\AquaDraw says why.");
    (*vm)->DestroyJavaVM(vm); return bad;
}
