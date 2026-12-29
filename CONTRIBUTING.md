# Contributing to bitMessages

Thank you for helping. Please read this before you open an issue or a pull request.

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
