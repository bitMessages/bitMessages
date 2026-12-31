# Contributing to bitMessages

Thank you for helping. Please read this before you open an issue or a pull request.

## The path: idea → research → design → code

A new feature, or a change that people will notice, goes through four steps, in this order. Each step is written in the same issue, so anybody can follow it.

1. **Idea.** Open an issue with the *Idea* form. Describe the problem first, then what you propose. Wait for a maintainer to agree before you go on: it is a pity to write code that cannot be merged.
2. **Research.** Write in the issue how other apps solve this, what Android, iOS and Bluetooth allow, and which [architecture document](docs/architecture/README.md) or [decision record (ADR)](docs/architecture/adr/README.md) it touches. If a fixed decision has to change, propose a new ADR.
3. **Design.** A change on the screen needs an agreed design before the code. The screens live in the [design repository](https://github.com/bitMessages/design). If that link does not open for you, the repository is not public yet: put a sketch or a mock-up in the issue instead. A change with nothing to see skips this step.
4. **Code.** Open a pull request that links the issue.

A bug fix, a test, a typo or a better sentence in the documentation needs no such path: open a pull request. If the fix is large, open an issue first.

## Issues

- Search the open and closed issues first. One bug or one idea per issue.
- Use the forms. For a bug, [SUPPORT.md](SUPPORT.md) says what we need: both phones, the app version, the steps.
- Issues are public. Do not put messages, names, keys or QR codes there, and check your screenshots.
- **Never report a security problem in an issue or a pull request.** Write to the address in [SUPPORT.md](SUPPORT.md).
- To work on an issue, say so in a comment, so that two people do not do the same work.

## Rules of the code

[AGENTS.md](AGENTS.md) is the full guide, for people as well as for coding agents: the modules, how to add a feature, the commands. Read it, and the documents in `docs/architecture/` for the area you change. The rules that matter most:

- **Clean Architecture and SOLID.** Dependencies point inward, and a feature never sees data or database types ([Principles](AGENTS.md#principles)). One class has one job; split a class that does everything.
- **KISS and YAGNI.** Build only what is needed today. No abstraction for later.
- **DRY.** Code that changes for the same reason lives in one shared function. Code that only looks alike may stay apart.
- **Types, not strings.** A status or a kind is an enum or a sealed type, so that the compiler finds the typo.
- **Folders by feature**, with the same layout inside each ([Components and DI](AGENTS.md#components-and-di)), and one type per file ([Files and folders](#files-and-folders)).
- **Dialogs and sheets** live in a `ChildSlot` of the component that shows them. A store never holds "dialog open" state.
- **Every schema change is a numbered migration** ([ADR-027](docs/architecture/adr/027-m1-raw-mode.md)). CI checks it.
- **A change to a fixed decision needs a new ADR** in `docs/architecture/adr/`.
- **Secrets** are never logged, printed or committed.

### Files and folders

A file name says what is inside, for a person who looks through the project and for an agent that searches by name.

- **One top-level type per file, named after it.** An interface, its implementation and its models are separate files.
- **Folders by topic**, in `core/` as well as in `feature/`: everything about messages is in `database/message/`. No `dao/`, `impl/` or `repository/` for a whole module, because one topic would lie in three places.
- **`model/` inside the topic**, once the topic has five models or more: data classes, enums, sealed results. The package follows the folder.
- **`main/` for the main component of a feature module** that has several components, with its own `store/` and `mapper/`. Every other component has a folder named for its role. `shared/ui` has the same folders.

What stays in one file:

- a sealed type and its cases;
- the State, Event and Effect of a reducer, beside it;
- a component and its factory (`DefaultChatComponent` and `DefaultChatComponentFactory`), because the factory only repeats the constructor;
- a type that only this file uses, and the extension functions of its type.

```
before                                      after
database/message/                           database/message/
  MessageDao.kt   the interface, the          MessageDao.kt          the interface
                  implementation and          DefaultMessageDao.kt   the implementation
                  24 models, 1300 lines       model/
                                                NewOutgoing.kt
                                                PeerEdit.kt
                                                ...
```

Move files in a commit of their own, without other edits, so that git keeps their history.

### Texts and translations

The app speaks more than sixty languages, and to translate every text on the way would cost a lot of time and tokens for texts that still change. So:

- **While you build, write every text in English only**, in `core/resources/src/commonMain/composeResources/values/`. Russian is no exception. The app shows the English text in the other languages until they have their own.
- **Before a release, all languages are filled in one pass**, in a pull request of its own with one commit for each language. No `v*.*.*` tag before `scripts/translations.py check` passes.

What your change needs from you:

- **A new text:** nothing more.
- **A changed text:** nothing more, the pass finds it. If a placeholder (`%1$s`) goes away or an array gets another length, delete that entry in the other languages, because the old translation would crash the app. `TranslationsTest` says where.
- **A removed text:** remove it in English. The pass removes the rest.

The pass before a release:

1. `scripts/translations.py` lists the English texts that are new or changed since the last pass, ready to translate, and the languages that lack them. CI shows the same list in the summary of the *quality* job.
2. Translate these lines into each language. Keep names, `%1$s` and the app's name "bitMessages", and give a plural the forms of that language. `scripts/translations.py add values-de < de.xml` puts the translated lines into the right files, over the old ones. A text of `InfoPlist.strings` goes into each `.lproj` by hand.
3. `scripts/translations.py done` writes down what is translated now, in `core/resources/translated-english/`. Nothing else changes that folder.
4. `scripts/translations.py check` and `./gradlew :core:resources:testAndroidHostTest` must pass.

To correct a translation, or to add a language, open a pull request at any time. A new language also goes into `locales_config.xml`, `knownRegions` of the Xcode project and the two system files; `TranslationsTest` names what is missing.

## Pull requests

- One topic per pull request, and one logical change per commit. The message says what changed and why.
- Add tests for new behavior and for the bug you fixed.
- **Format.** [ktfmt](https://github.com/Kotlin/ktfmt) formats the Kotlin code. Turn it on once per clone, and every commit formats its own files:

  ```bash
  git config core.hooksPath .githooks
  git config blame.ignoreRevsFile .git-blame-ignore-revs   # git blame skips the commits that only format
  ```

  By hand: `scripts/format.sh` formats everything, `scripts/format.sh <files>` only these files. CI checks the format, because a hook can be skipped.
- **Code quality.** `scripts/detekt.sh` runs [detekt](https://detekt.dev). Old findings are in `config/detekt/baseline.xml`, a new one fails CI. Fix it. If the rule is wrong for this code, change `config/detekt/detekt.yml` in a commit of its own and say why.
- Run the narrowest Gradle checks that cover your change (see `AGENTS.md`, ["Commands"](AGENTS.md#commands)). Gradle needs JDK 21; the iPhone app also needs a Mac with Xcode.
- Say in the description what you checked and what you did not, above all on real phones: Bluetooth behaves differently there.
- **For a change on the screen, please put pictures of the screens into the description**, so that everybody sees the change without building the app:
  - every screen that changed, in light and in dark; for a changed screen also how it was before, if that helps;
  - drag the files into the description on GitHub. Do not commit them to the repository;
  - use invented names and messages. No real people, chats, keys or QR codes of a phone in use.
- CI must be green. A maintainer reviews and merges.

## License of contributions (inbound = outbound)

BitMessage is licensed under the GNU General Public License version 3 (`LICENSE`), with an additional permission under section 7 that allows distribution through app stores such as the Apple App Store and Google Play (`LICENSE-EXCEPTION.md`).

When you submit a contribution, you license it under those same terms: GPLv3 together with that additional permission. You also confirm that you have the right to do so. If your employer holds rights in your work, you have its permission.

Code copied from elsewhere can come in only if its license is compatible with GPLv3 and lets us ship through app stores. Say where it comes from in the pull request.

## Sign-off

End the description of every pull request with this line:

```
I license this contribution under GPLv3 with the BitMessage app-store permission (LICENSE-EXCEPTION.md), and I have the right to do so.
```

A pull request without this line cannot be merged.
