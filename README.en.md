# AI Usage Monitor

[Português](README.md) · **English** · [Español](README.es.md)

See how much is left of your **Codex**, **Gemini** and **Claude** quotas, when each one renews, and whether your pace fits until then. It sits in the Linux panel, on the Android home screen and on your watch.

![AI Usage Monitor in the Linux panel, in the phone widget and on the watch](docs/img/aparelhos.jpg)

<sub>3D scene of the devices I use it on. The screens are real captures from the same moment.</sub>

The number is what is **left**. The white mark is the time left until renewal: a bar past the mark means you can keep going. Green is fine, yellow asks for attention, red is at the limit and gray is old data.

> **The interface is in Portuguese only** for now. The code comments are in English.

## How it works

```text
codex · agy · claude   (official CLIs, with your login)
          │
   ai-usage-daemon     PC or Raspberry Pi · listens only on the machine itself
          │
          ├── Cinnamon applet and window   (local file)
          └── Tailscale, private HTTPS ──► phone ──► watch
```

A Rust service asks the official CLIs every 2 minutes how much of your subscription is left. Asking does not use any quota. Your data stays between your devices. If an answer is incomplete or in an unknown format, the app keeps the last reading, marks it as old and says which provider failed, instead of making up a number.

## Install

You need Linux with systemd, Rust 1.85 or newer, a C compiler, curl, and at least one of the CLIs signed in with a **subscription** (API keys have no quota to show). The panel applet needs Cinnamon.

```bash
git clone https://github.com/fabiamdamaceno/ai-usage-monitor.git
cd ai-usage-monitor
```

**With an AI assistant (easiest):** open Claude Code, Codex or another terminal AI in this folder and ask:

> Read docs/instalar-com-ia.md and install it for me. Talk to me in English.

**On your own:**

1. **On the PC:** run `scripts/install.sh`. Every provider you subscribe to should end with `[ok]`; `[login]` means that CLI needs you to sign in. Ignore the ones you do not use.
2. **See it,** on Cinnamon: System Settings → Applets → AI Usage Monitor → +, or run `~/.local/bin/ai-usage-window`. On GNOME and other desktops there is no applet: use the window, which is untested there. If something is missing, `~/.local/bin/ai-usage-daemon doctor` tells you what.
3. **On the phone (optional):** you need the same [Tailscale](https://tailscale.com/download) account on both, plus JDK 17 to 21 and the Android SDK to build the app. One command at a time:

```bash
scripts/setup_tailscale.sh              # publishes the service to your own devices only
scripts/install_android.sh phone        # phone on USB
~/.local/bin/ai-usage-daemon pair       # QR code that sets up the app
```

To update: `git pull && scripts/install.sh`. The [full guide](docs/instalar-com-ia.md) (in Portuguese) covers the watch, the Raspberry Pi, common problems and [uninstalling](docs/instalar-com-ia.md#desinstalar).

## What was tested

| Part | Status |
|---|---|
| Service, applet and window | In use on Linux Mint 21 with Cinnamon |
| Phone | In use on a Galaxy M35. Other phones with Android 9+ should work |
| Watch | In use on a Galaxy Watch8 40 mm |
| Raspberry Pi | Not tested on the device yet |

## Security

- The service listens only on `127.0.0.1`. Tailscale carries it to the phone, over HTTPS, inside your private network.
- Every reading requires a 256-bit token, stored in a file only your user can read.
- The project never reads or copies the CLIs' credentials. It only runs their commands.

## License

[MIT](LICENSE) © 2026 Fábiam Damaceno. Independent project, not affiliated with OpenAI, Google, Anthropic or Samsung.
