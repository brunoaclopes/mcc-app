# Translating the apps

Every text of the machine app and the phone app is in one file per language:

    common/src/main/assets/i18n/en.properties    English (the reference)
    common/src/main/assets/i18n/pt.properties    European Portuguese
    common/src/main/assets/i18n/<code>.properties

Both apps put every file in this folder into their language picker, and the phone app also lists it in Android's
per-app language setting. Adding a language needs no code change: the next release that has the file offers it.

You don't need Kotlin, Android Studio or Git to translate. A plain text editor (UTF-8) is enough.

## Recipe language

Recipes are shown in the language of the interface: every recipe (repository, built-in programs, "My recipes")
appears, in that language when its file has it, else in English, else in any language it has. Online sources are
asked in that language too (Monsieur Cuisine with `Accept-Language`, Moulinex with its market for the language), with
English as the fallback. Nothing in the language file is needed for this.

When a recipe lacks the interface language and the AI is set up, its page offers *Translate*: the AI translates only
the texts, the app checks that the amounts and steps did not change, and keeps the translation on the device. With the
upload service configured, it is also added to the recipe's file in the repository (docs/RECIPE-UPLOAD.md), so other
devices get it.

`language.recipes = en` (optional) shows recipes in another language than the interface, e.g. for a language whose
recipes you'd rather read in English untranslated. `L.s.recipeLanguage` is that override, else the interface code.

## The file

```properties
language.name = Italiano          # the language's own name, as the picker shows it
language.locale = it-IT           # for dates and capital letters

navHome = Home
cancelRecipeBody = {title} closes and the machine stops if it is running.
recipesCount.one = 1 recipe
recipesCount.other = {n} recipes
```

- Translate the text after `=`. Never change the key on the left.
- `{title}`, `{n}`, `{g}`… are filled in by the app (a recipe name, a number, grams). Keep each of them; you may move
  them within the sentence.
- `.one` is the text for exactly 1, `.other` for any other number.
- `\n` is a line break.
- Lines starting with `#` are notes for you; the app never shows them.
- Keep texts about as long as the English ones: the machine's screen is small and many texts are on buttons.

A few texts are built from parts. For example, `stepSentence.cook` is
`Cook at {temp} °C for {time}{speedPart}{reversePart}.` and the app fills `{speedPart}` with `stepSentence.cookSpeed`
(", speed 3") or nothing. The notes in the file point these out.

## Adding a language

1. Start the file. With Python 3:

       python3 tools/i18n.py new it Italiano it-IT

   This writes `it.properties` with every text marked as still to translate:

       # TRANSLATE: navHome = Home

   (Without Python, copy `en.properties` to `it.properties` and change the three `language.` lines.)
2. Translate each line, then delete `# TRANSLATE: ` in front of it. You can stop at any point: texts not translated
   yet show in English.
3. See how far you are:

       python3 tools/i18n.py status

   It also reports placeholders that don't match the English text.
4. Send the file: open a pull request, or attach it to an issue and a maintainer adds it.

## When the apps gain new texts

New texts are added to `en.properties` (and `pt.properties`) with the code that uses them. To add the new ones to
your language, in the right place and marked `# TRANSLATE:`:

    python3 tools/i18n.py update it

## Checks

`LanguageFilesTest` (run on every pull request) fails when:

- a language has a key English doesn't, or a text whose `{placeholders}` differ from the English one;
- English or Portuguese is missing a text (they are kept complete with the code; other languages may lag behind,
  and the test lists what they are missing);
- the code asks for a text that is not in `en.properties`.

## For developers

- `common/src/main/kotlin/mcc/app/i18n/Strings.kt` (shared and machine texts) and
  `phone/src/main/kotlin/mcc/phone/PhoneStrings.kt` (the `phone.` keys) read the files. A new text is a key in
  `en.properties` and `pt.properties` plus one line in one of these classes; `python3 tools/i18n.py update <code>`
  then adds it to the other languages.
- Grammar that differs by number or case (plurals, step sentences, enum names) is chosen in Kotlin; only the
  wording is in the files. Durations ("2 min 5 s") and short times ("1 h 30") are the same in every language and
  stay in the code.
- Use `L.s.recipeLanguage`, not `L.s.code`, for anything about recipes (see *Recipe language* below).
- The apps load the files from their assets (`L.init(assets)` in `MachineApp` and `PhoneApp`); unit tests read them
  from the classpath.
