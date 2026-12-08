package app.muted;

// Runs inside Shizuku's shell-privileged process (see ColorService).
interface IColorService {
    // Reserved transaction id: Shizuku calls this when it wants the process to exit.
    void destroy() = 16777114;

    // level: 0.0 = grayscale, 1.0 = normal color.
    // Returns "" on success, otherwise a diagnostic listing why every method failed.
    String setSaturation(float level) = 1;

    // Which method worked last ("color_display" or "surfaceflinger"), or "" if none.
    String activeMethod() = 2;
}
