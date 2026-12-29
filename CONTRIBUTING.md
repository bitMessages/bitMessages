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

## Before you open a pull request

- Read `AGENTS.md` and the architecture documents in `docs/architecture/` for the area you change.
- Keep one logical change per commit.
- Run the narrowest Gradle checks that cover your change (see `AGENTS.md`, "Commands").
