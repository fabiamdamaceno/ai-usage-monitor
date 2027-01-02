# AI Usage Monitor

[English](README.md) · **Español** · [Português](README.pt-BR.md)

[![CI](https://github.com/fabiamdamaceno/ai-usage-monitor/actions/workflows/ci.yml/badge.svg)](https://github.com/fabiamdamaceno/ai-usage-monitor/actions/workflows/ci.yml) [![Licencia MIT](https://img.shields.io/badge/licencia-MIT-blue)](LICENSE)

Cuánto queda de tus cuotas de **Codex**, **Gemini** y **Claude**, cuándo se renueva cada una y si tu ritmo alcanza hasta entonces. Se ve en la barra de Linux, en la pantalla de inicio de Android y en el reloj.

![AI Usage Monitor en la barra de Linux, en el widget del celular y en el reloj](docs/img/aparelhos.jpg)

El número es lo que **queda**. La marca blanca es el tiempo que falta para renovarse: si la barra pasa la marca, el ritmo es tranquilo. Verde está bien, amarillo pide atención, rojo está al límite y gris es un dato antiguo.

![Si la barra pasa la marca, puedes seguir. Si no llega, mejor frenar](docs/img/como-ler.jpg)

<sub>Escena 3D de los dispositivos en los que lo uso. Las pantallas son capturas reales del mismo instante.</sub>

## Cómo funciona

```text
codex · agy · claude   (CLI oficiales, con tu sesión)
          │
   ai-usage-daemon     PC o Raspberry Pi · solo escucha en la propia máquina
          │
          ├── applet de Cinnamon y ventana   (archivo local)
          └── Tailscale, HTTPS privado ──► celular ──► reloj
```

Un servicio en Rust pregunta a las CLI oficiales, cada 2 minutos, cuánto queda de tu suscripción. Si todas fallan, espacia los intentos. Consultar no gasta cuota. Los datos quedan en tus dispositivos.

## Instalar

```bash
git clone https://github.com/fabiamdamaceno/ai-usage-monitor.git
cd ai-usage-monitor
```

**Con ayuda de una IA (lo más fácil):** abre Claude Code, Codex u otra IA de terminal en esta carpeta y pídele:

> Lee docs/install-with-ai.md e instálalo por mí. Háblame en español.

**Por tu cuenta**, en un Linux con systemd, Rust 1.85 o posterior, un compilador de C, curl y al menos una de las CLI con sesión iniciada en una cuenta con **suscripción** (las claves de API no tienen cuota que mostrar):

#### 1. En el PC

```bash
scripts/install.sh
```

Al final, cada proveedor que tengas contratado debe aparecer con `[ok]`. Si aparece `[login]`, inicia sesión con el comando indicado; la pantalla se actualiza en un máximo de 2 minutos. Ignora los que no uses.

**Para verlo:**

- **En la barra, solo en Cinnamon:** Configuración del sistema → Applets → AI Usage Monitor → +
- **En una ventana:** `~/.local/bin/ai-usage-window`. Es la opción en GNOME y otros escritorios, donde aún no se ha probado.

¿Falta algo? `~/.local/bin/ai-usage-daemon doctor` dice qué.

#### 2. En el celular (opcional)

Necesitas una cuenta de [Tailscale](https://tailscale.com/download), la misma en el PC y en el celular, y el [Android SDK con JDK 17 a 21](docs/install-with-ai.md#4-phone) para compilar la app. Un comando a la vez:

```bash
scripts/setup_tailscale.sh              # publica el servicio solo para tus dispositivos
scripts/install_android.sh phone        # con el celular conectado por USB
~/.local/bin/ai-usage-daemon pair       # código QR que configura la app
```

El reloj, la Raspberry Pi y los problemas comunes están en la [guía completa](docs/install-with-ai.md) (en inglés; también en [portugués](docs/instalar-com-ia.md)).

### Idioma

La interfaz está disponible en **English** (predeterminado) y **Português**. Quien actualiza una instalación anterior mantiene el portugués.

- **En el PC:** cámbialo en la pestaña **System** del applet, en los ajustes del applet en Cinnamon (**Language / Idioma**) o escribiendo `AI_USAGE_LANG=pt` (o `en`) en `~/.config/ai-usage-monitor/daemon.local.env`. La ventana, el servicio y los comandos de terminal siguen el mismo ajuste.
- **En el celular y el reloj:** abre **Settings → Language** en la app del celular. El reloj sigue al celular automáticamente.

### Actualizar

```bash
git pull
scripts/install.sh                      # conserva el token, el historial, el idioma y el modo espejo
scripts/install_android.sh phone        # si la app cambió; para el reloj, usa watch IP:PUERTO
```

No muevas ni borres esta carpeta: el applet se lee desde aquí. Después de actualizar, recarga el applet o vuelve a iniciar sesión.

### Desinstalar

Los comandos están en la [guía](docs/install-with-ai.md#uninstall).

## Qué se ha probado

| Parte | Estado |
|---|---|
| Servicio, applet y ventana | En uso en Linux Mint 21 con Cinnamon |
| Celular | En uso en un Galaxy M35. Otros con Android 9+ deberían funcionar |
| Reloj | En uso en un Galaxy Watch8 de 40 mm. El diseño se adapta al tamaño de la pantalla |
| Raspberry Pi | Aún sin probar en el dispositivo. Sí se probó el modo en que el PC refleja otro servidor |

## Seguridad

- El servicio solo escucha en `127.0.0.1`. Tailscale lo lleva al celular, con HTTPS, dentro de tu red privada.
- Toda lectura exige un token de 256 bits, creado en la instalación y guardado en un archivo que solo tu usuario puede leer.
- Las apps rechazan `http://` fuera del propio dispositivo, para que el token nunca viaje sin cifrar.
- El proyecto no lee ni copia las credenciales de las CLI. Solo ejecuta sus comandos.

Quien tenga el token puede ver porcentajes, plan y saldo de créditos, y pedir una nueva lectura. No da acceso a tus cuentas. Para cambiarlo, borra `~/.config/ai-usage-monitor/api.token`, reinicia el servicio y vuelve a ejecutar `pair`.

## Límites conocidos

- Las CLI pueden cambiar el formato de la respuesta. Si llega incompleta o distinta, la app conserva el último dato, lo marca como antiguo y dice qué proveedor falló, en vez de inventar un número.
- Los límites semanales de un solo modelo de Claude no aparecen, solo el de todos los modelos.
- Para ahorrar batería, con la pantalla apagada el widget se actualiza cada 15 minutos o más. Con un reloj vinculado, cada 8.
- Algunas esferas de reloj ignoran el color que envía la app y usan el de su propio tema.

## Desarrollar

| Carpeta | Contenido |
|---|---|
| `daemon/` | Servicio en Rust: `adapters/` (una CLI por archivo), `collector.rs` (ciclo de lectura), `storage.rs` (SQLite), `api.rs` (HTTP) |
| `desktop-cinnamon/` | Applet (GJS) y ventana (Python, GTK3) |
| `android-wear/` | `:shared` (modelos y reglas), `:app` (celular), `:wear` (reloj) |
| `design-tokens/` | Colores en `tokens.json`; `generate.py` crea el Kotlin y el CSS |
| `tests/` | Laboratorio, regresión rápida y personas que prueban el uso ([cómo ejecutarlos](tests/README.md), en portugués) |

```bash
export ANDROID_HOME="$HOME/Android/Sdk"
cargo test --manifest-path daemon/Cargo.toml
node --test desktop-cinnamon/tests/applet.test.js
cd android-wear && ./gradlew :shared:test
```

Qué devuelve cada CLI y cómo se decide el color está en [docs/formatos-das-clis.md](docs/formatos-das-clis.md) (en portugués). Para añadir otro proveedor, crea un archivo en `daemon/src/adapters/` y regístralo en `LocalProviders`: ya aparece en las pantallas con su nombre y un icono neutro. El icono, los filtros y las complicaciones del reloj se añaden en cada cliente.

## Licencia

[MIT](LICENSE) © 2026 Fábiam Damaceno.

Proyecto independiente, sin vínculo con OpenAI, Google, Anthropic ni Samsung. Los nombres pertenecen a sus respectivas empresas.
