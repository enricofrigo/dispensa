# Contributing to this Project

Thank you for your interest in contributing! We welcome code contributions, translations, bug reports, and feature requests.

By contributing to this repository, you help improve Dispensa, an Android app for tracking stored food and reducing food waste.

## Contributor License Agreement (CLA)

By submitting a Pull Request (PR) to this project, you agree to the following terms: 

1. **License Grant**: You grant the project owner a perpetual, worldwide, non-exclusive, no-charge, royalty-free, irrevocable license to use, modify, display, and distribute your contributions.
2. **Relicensing Rights**: You agree that the project owner reserves the right to change or update the license of the entire project (including your contributions) in the future to other Open Source licenses (e.g., MIT, Apache 2.0, GPL) or commercial licenses.
3. **Original Work**: You represent that your contribution is your original creation and you have the legal right to submit it.

*Opening a Pull Request constitutes your implicit acceptance of this CLA.* 

## How to Contribute

### 1. Reporting Bugs & Feature Requests

- Search existing Issues to make sure the issue or proposal has not been reported yet.
- Open a new Issue with a clear title and a detailed description of the bug or your proposal.
- Include the app version, Android version, device model, and steps to reproduce when reporting a bug.

### 2. Submitting Translations (Localization)

- Copy `app/src/main/res/values/strings.xml` to `app/src/main/res/values-XX/strings.xml`, where `XX` is the Android locale qualifier (for example, `ca` for Catalan or `pt-rBR` for Brazilian Portuguese).
- Translate every string. Keep all resource names, XML attributes, and formatting placeholders such as `%1$s` unchanged.
- Add the new language to the language settings:
  - Add `language_XX` to `app/src/main/res/values/arrays.xml` and add the matching locale code to `language_values`.
  - Add a default English name in `app/src/main/res/values/language_XX.xml` (for example, `<string name="language_catalan">Catalan</string>`).
  - Add a translated `language_XX` entry to each existing translated `strings.xml`, such as `Català`, `Catalano`, or `Каталанский`.
  - Add the locale code to `app/src/main/res/xml/locales_config.xml`.
- Add the locale to `toSpeechLanguageTag()` in `app/src/main/java/eu/frigo/dispensa/util/LocaleHelper.java` with the appropriate speech-recognition tag (for example, `ca` → `ca-ES`).
- Use clear terminology for food products, storage locations, expiry dates, and quantities. Build the app, test switching to and from the new language, check placeholders, and verify voice recognition if applicable.

### 3. Code Contributions

1. Fork the repository and create your branch from `main`.
2. Ensure your code is clean, documented, and follows standard formatting.
3. Write or update tests if applicable.
4. Open a Pull Request with a clear explanation of your changes.
