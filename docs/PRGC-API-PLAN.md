# PRGC Launcher and the club API

Written 2026-11-30 against **API v1** (`https://www.playretrogamesclub.com/api/v1/`).

The club API v1 covers everything the Android launcher used to scrape from the club's web pages, so
the app no longer reads any HTML.

## Requests

1. **A RetroAchievements console ID.** Add a `retroachievements_console_id` field (e.g. 3 for SNES)
   next to `console_short`. This would make it slightly easier for me to pull the name of the console
2. **`manual_url`** per game, like `guide_url`, since the game page already links to a manual PDF. If you don't want to because of copyright that's cool too

## Random Questions

- [ ] Does `hundred_percent` include `mastered`, so softcore-only 100ers would be
  `hundred_percent - mastered`?
- [ ] Is there a reason you call it PC-Engine instead of Turbographix-16? I'll just change it manually in my app to keep it NA centric, but I wondered why you did it.
