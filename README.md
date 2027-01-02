# AI Usage Monitor

**English** · [Español](README.es.md) · [Português](README.pt-BR.md)

[![CI](https://github.com/fabiamdamaceno/ai-usage-monitor/actions/workflows/ci.yml/badge.svg)](https://github.com/fabiamdamaceno/ai-usage-monitor/actions/workflows/ci.yml) [![MIT license](https://img.shields.io/badge/license-MIT-blue)](LICENSE)

How much is left of your **Codex**, **Gemini** and **Claude** quotas, when each one resets, and whether your pace will last until then. It sits in the Linux panel, on the Android home screen and on your watch.

![AI Usage Monitor in the Linux panel, in the phone widget and on the watch](docs/img/aparelhos.jpg)

The number is what is **left**. The white marker is the time left until the reset: a bar past the marker means a comfortable pace. Green is fine, yellow asks for attention, red is at the limit and gray is old data.

![Bar past the marker: keep going. Bar short of the marker: slow down](docs/img/como-ler.jpg)

<sub>3D scene of the devices I use it on. The screens are real captures from the same moment.</sub>

## How it works

```text
codex · agy · claude   (official CLIs, with your login)
          │
   ai-usage-daemon     PC or Raspberry Pi · listens only on the machine itself
          │
          ├── Cinnamon applet and window   (local file)
          └── Tailscale, private HTTPS ──► phone ──► watch
```

A Rust service asks the official CLIs every 2 minutes how much of your subscription is left. If all of them fail, it spaces out the attempts. Asking does not use any quota. Your data stays on your devices.

## Install

```bash
git clone https://github.com/fabiamdamaceno/ai-usage-monitor.git
cd ai-usage-monitor
```

**With an AI assistant (easiest):** open Claude Code, Codex or another terminal AI in this folder and ask:

> Read docs/install-with-ai.md and install it for me.

**On your own**, on Linux with systemd, Rust 1.85 or newer, a C compiler, curl and at least one of the CLIs already signed in to an account with a **subscription** (API keys have no quota to show):

#### 1. On the PC

```bash
scripts/install.sh
```

At the end, every provider you subscribe to should show `[ok]`. If you see `[login]`, sign in with the command it gives you; the screen updates within 2 minutes. Ignore the ones you do not use.

**To see it:**

- **In the panel, Cinnamon only:** System Settings → Applets → AI Usage Monitor → +
- **In a window:** `~/.local/bin/ai-usage-window`. This is the way to go on GNOME and other desktops, where it has not been tested yet.

Something missing? `~/.local/bin/ai-usage-daemon doctor` tells you what.

#### 2. On the phone (optional)

You need a [Tailscale](https://tailscale.com/download) account, the same one on the PC and the phone, and the [Android SDK with JDK 17 to 21](docs/install-with-ai.md#4-phone) to build the app. One command at a time:

```bash
scripts/setup_tailscale.sh              # publishes the service to your own devices only
scripts/install_android.sh phone        # with the phone on USB
~/.local/bin/ai-usage-daemon pair       # QR code that sets up the app
```

The watch, the Raspberry Pi and common problems are in the [full guide](docs/install-with-ai.md).

### Language

The interface is available in **English** (default) and **Português**. Existing installations keep Portuguese when updating.

- **On the PC:** change it in the applet's **System** tab, in Cinnamon applet settings (**Language / Idioma**), or by setting `AI_USAGE_LANG=pt` (or `en`) in `~/.config/ai-usage-monitor/daemon.local.env`. The window, service and CLI commands follow the same setting.
- **On the phone and watch:** open **Settings → Language** in the phone app. The watch follows the phone automatically.

### Update

```bash
git pull
scripts/install.sh                      # keeps the token, history, language and mirror mode
scripts/install_android.sh phone        # if the app changed; for the watch, use watch IP:PORT
```

Do not move or delete this folder: the applet is read from here. After updating, reload the applet or log in again.

### Uninstall

The commands are in the [guide](docs/install-with-ai.md#uninstall).

## What was tested

| Part | Status |
|---|---|
| Service, applet and window | In use on Linux Mint 21 with Cinnamon |
| Phone | In use on a Galaxy M35. Other phones with Android 9+ should work |
| Watch | In use on a Galaxy Watch8 40 mm. The layout follows the screen size |
| Raspberry Pi | Not tested on the device yet. The mode that lets the PC mirror another server was tested |

## Security

- The service listens only on `127.0.0.1`. Tailscale carries it to the phone, over HTTPS, inside your private network.
- Every reading requires a 256-bit token, created during installation and stored in a file only your user can read.
- The apps refuse `http://` outside the device itself, so the token never travels in the clear.
- The project never reads or copies the CLIs' credentials. It only runs their commands.

Whoever has the token can see percentages, plan and credit balance, and can request a new reading. It gives no access to your accounts. To replace it, delete `~/.config/ai-usage-monitor/api.token`, restart the service and run `pair` again.

## Known limits

- The CLIs may change their output. If an answer is incomplete or different, the app keeps the last reading, marks it as old and says which provider failed, instead of making up a number.
- Claude's weekly limits for a single model are not shown, only the one for all models.
- To save battery, the widget updates every 15 minutes or more while the screen is off. With a paired watch, every 8.
- Some watch faces ignore the color sent by the app and use their own theme.

## Develop

| Folder | Contents |
|---|---|
| `daemon/` | Rust service: `adapters/` (one CLI per file), `collector.rs` (collection cycle), `storage.rs` (SQLite), `api.rs` (HTTP) |
| `desktop-cinnamon/` | Applet (GJS) and window (Python, GTK3) |
| `android-wear/` | `:shared` (models and rules), `:app` (phone), `:wear` (watch) |
| `design-tokens/` | Colors in `tokens.json`; `generate.py` creates the Kotlin and the CSS |
| `tests/` | Lab, quick regression and personas that try the project out ([how to run](tests/README.md), in Portuguese) |

```bash
export ANDROID_HOME="$HOME/Android/Sdk"
cargo test --manifest-path daemon/Cargo.toml
node --test desktop-cinnamon/tests/applet.test.js
cd android-wear && ./gradlew :shared:test
```

What each CLI returns and how the color is decided is in [docs/formatos-das-clis.md](docs/formatos-das-clis.md) (in Portuguese). To add a provider, create a file in `daemon/src/adapters/` and register it in `LocalProviders`: it already shows up on the screens with its own name and a neutral icon. The icon, filters and watch complications are added in each client.

## License

[MIT](LICENSE) © 2026 Fábiam Damaceno.

Independent project, not affiliated with OpenAI, Google, Anthropic or Samsung. The names belong to their respective companies.
