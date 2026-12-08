# Translating Muted

All user-visible text lives in Android string resources. There are no strings
hard-coded in the Compose screens, so adding a language only requires a new
`strings.xml`.

## Where the strings are

- Default (English): `app/src/main/res/values/strings.xml`
- Spanish (reference translation): `app/src/main/res/values-es/strings.xml`
- Per-app language list: `app/src/main/res/xml/locales_config.xml`

English and Spanish are picked from the in-app language selector in Settings
and, on Android 13+, from the system per-app language screen.

## Add a language

1. Pick the Android locale qualifier. Examples:

   | Language | Folder |
   |---|---|
   | German | `values-de` |
   | French | `values-fr` |
   | Spanish | `values-es` |
   | Brazilian Portuguese | `values-pt-rBR` |
   | Simplified Chinese | `values-zh-rCN` |
   | Serbian (Latin) | `values-b+sr+Latn` |

   The full list is in the Android documentation for
   [locale qualifiers](https://developer.android.com/guide/topics/resources/providing-resources#LocaleQualifier).

2. Create `app/src/main/res/values-<qualifier>/strings.xml` and copy
   `values/strings.xml` into it.

3. Translate only the text between the tags. Keep every `name="..."` exactly
   as it is. Android falls back to English for missing keys, so partial
   translations are allowed.

4. Add the same locale code to `locales_config.xml`:

   ```xml
   <locale android:name="de" />
   ```

   This makes the language appear in the system per-app language picker on
   Android 13+ (Settings → Apps → Muted → Language).

## Rules for translators

- Keep placeholders intact and in the right order: `%1$s`, `%2$s`, `%1$d`.
  You can reorder numbered placeholders in a sentence, but do not remove them.
- A literal percent sign in a formatted string is written as `%%`
  (for example `Color: %1$d%%`).
- Keep `\n` line breaks. You can add or move them to fit the layout.
- Escape apostrophes as `\'` (Android resource syntax), for example
  `doesn\'t`. Do not use smart quotes inside resource strings.
- Do not translate technical engine identifiers such as `color_display` and
  `surfaceflinger`; they are produced by the Shizuku service at runtime and
  are shown verbatim in Diagnostics.
- `app_name` and `header_title` are the brand name. Translate them only if
  there is an official localized name for the app.
- Engine failure text from `ColorService` is diagnostic output and remains in
  English on purpose.

## Test a translation

- In Android Studio, open `strings.xml` and use the Translation Editor, or run
  the app with the system language changed.
- Per-app language (Android 13+):
  `adb shell cmd locale set-app-locales app.muted --locales de`
  then force-stop and relaunch the app.
- Enable **Pseudolocales** in Developer options to spot text that is too long
  or clipped.
- For quick layout checks, Android Studio's Compose previews use the selected
  locale in the preview panel.

## What is not in strings.xml

These are intentionally not translated:

- The AIDL interface and method names.
- Values returned by the engine (`color_display`, `surfaceflinger`).
- Technical error descriptions from the privileged service.

User-facing wrappers around those values (for example
"Working via %1$s") are translated.
