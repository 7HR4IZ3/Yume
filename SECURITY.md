# Security policy

## Reporting a vulnerability

Please don't report security problems in public issues.

Use GitHub's [private vulnerability reporting](https://github.com/7HR4IZ3/Yume/security/advisories/new) instead. Include:

- what the problem is and where it is (file, screen or flow),
- steps to reproduce it,
- the impact you expect.

You should get a reply within a week. Once a fix ships, you'll be credited in the release notes unless you'd rather not be.

## Scope

Yume is a client app. It has no accounts or servers of its own, and it stores everything on the device. Areas of interest include:

- The local media server (bound to `127.0.0.1`) that serves saved episodes to the player
- Handling of downloaded playlists, keys and files
- Backup import (parsing files the user picks)
- Deep links (`yume://…`) and widget intents
