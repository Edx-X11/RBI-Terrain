/* RBI Terrain's Windows launcher, by Maddie/Matta (E_DX). MIT licence.
   Starts the Java beside it with the app, passing on any file it was given. Works from Windows 7 up. */
#define UNICODE
#define _UNICODE
#define _WIN32_WINNT 0x0601
#include <windows.h>
#include <wchar.h>

#define ROOM 32000

int WINAPI WinMain(HINSTANCE me, HINSTANCE before, LPSTR line, int show) {
    static wchar_t dir[ROOM], run[ROOM];
    STARTUPINFOW start;
    PROCESS_INFORMATION started;
    const wchar_t *rest = GetCommandLineW();
    wchar_t *cut;
    DWORD n = GetModuleFileNameW(NULL, dir, 4000);
    (void)me; (void)before; (void)line; (void)show;
    if (n == 0 || n >= 4000 || !(cut = wcsrchr(dir, L'\\'))) return 1;
    *cut = 0;
    /* Skip our own name to get to what we were given. */
    if (*rest == L'"') { rest++; while (*rest && *rest != L'"') rest++; if (*rest) rest++; }
    else while (*rest && *rest != L' ' && *rest != L'\t') rest++;
    if (wcslen(dir) * 2 + wcslen(rest) + 200 > ROOM) return 1;
    wcscpy(run, L"\"");
    wcscat(run, dir);
    wcscat(run, L"\\jre\\bin\\javaw.exe\" " JAVA_OPTIONS L" -jar \"");
    wcscat(run, dir);
    wcscat(run, L"\\rbi-terrain.jar\"");
    wcscat(run, rest);
    ZeroMemory(&start, sizeof start);
    start.cb = sizeof start;
    if (!CreateProcessW(NULL, run, NULL, NULL, FALSE, 0, NULL, NULL, &start, &started)) {
        MessageBoxW(NULL, L"RBI Terrain couldn't start. Extract the whole zip to a folder first, then open RBI Terrain from there.", L"RBI Terrain", MB_OK | MB_ICONINFORMATION);
        return 1;
    }
    CloseHandle(started.hThread);
    CloseHandle(started.hProcess);
    return 0;
}
