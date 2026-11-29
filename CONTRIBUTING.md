# Contributing

Thank you for wanting to help. Before you write any code, a fair warning.

## Ideas first, code rarely

Kitsu is built by one person with strong opinions about how it should look, sound and behave.
**Pull requests are rarely merged as they are.** More often a good one is read, closed, and its idea is
reimplemented to fit the rest of the code. This is not a judgement on your work. It is the cheapest way
to keep one consistent design.

What helps the most:

- **Bug reports** with steps to reproduce, the version and the device.
  Use the [bug form](https://github.com/loklifay/kitsu/issues/new/choose).
- **Ideas**, with the problem they solve rather than only the solution.
  Post them in [Discussions › Ideas](https://github.com/loklifay/kitsu/discussions/new?category=ideas).
- **Files that play wrong**: a track with odd tags, a CUE sheet that splits badly, a format that fails.
  Describe the file, and attach it only if you have the right to share it.
- **Testing on hardware we lack**: USB DACs, car head units, Chromecast receivers, unusual Android builds.

## If you still want to send a pull request

1. Open an issue first and wait for a "yes, go ahead". A pull request without one may be closed unread.
2. Keep it small and about one thing.
3. Run the gate before pushing:
   `./gradlew :app:compileDebugKotlin :app:ktlintCheck :app:detekt :app:testDebugUnitTest`.
   Follow the style of the code around your change, and keep comments rare and short.
4. Every user-visible string is a resource in both `values/strings.xml` and `values-ru/strings.xml`.
   The Russian one may stay in English if you cannot translate it.
5. A change to the database schema comes with a migration: user data is never dropped on upgrade.
6. The Wi-Fi transfer page in `wifi-web/` is built with Bun only (`bun install`, `bun run embed`).

## Licensing of contributions

Every contribution is made under the [Contributor License Agreement](CLA.md). In short: you keep your
copyright, and the project may distribute your work under any licence it chooses, while it always stays
available under an open source one. You agree by ticking the box in the pull request.

## Security

Never report a vulnerability in a public issue or pull request. See [SECURITY.md](SECURITY.md).
