# AI Usage Monitor

[Português](README.md) · [English](README.en.md) · **Español**

Cuánto queda de tus cuotas de **Codex**, **Gemini** y **Claude**, cuándo se renueva cada una y si tu ritmo alcanza hasta entonces. Se ve en la barra de Linux, en la pantalla de inicio de Android y en el reloj.

![AI Usage Monitor en la barra de Linux, en el widget del móvil y en el reloj](docs/img/aparelhos.jpg)

<sub>Escena 3D de los dispositivos en los que lo uso. Las pantallas son capturas reales del mismo instante.</sub>

El número es lo que **queda**. La marca blanca es el tiempo que falta para renovar: si la barra la supera, puedes seguir tranquilo. Verde está bien, amarillo pide atención, rojo está al límite y gris es un dato antiguo.

> Por ahora, **la interfaz está solo en portugués**. Los comentarios del código están en inglés.

## Cómo funciona

```text
codex · agy · claude   (CLI oficiales, con tu sesión)
          │
   ai-usage-daemon     PC o Raspberry Pi · solo escucha en la propia máquina
          │
          ├── applet de Cinnamon y ventana   (archivo local)
          └── Tailscale, HTTPS privado ──► móvil ──► reloj
```

Un servicio en Rust pregunta a las CLI oficiales, cada 2 minutos, cuánto queda de tu suscripción. Consultar no gasta cuota. Los datos quedan entre tus dispositivos. Si una respuesta llega incompleta o en un formato desconocido, la app conserva el último dato, lo marca como antiguo y dice qué proveedor falló, en vez de inventar un número.

## Instalar

Necesitas Linux con systemd, Rust 1.85 o posterior, un compilador de C, curl y al menos una de las CLI con sesión iniciada en una **suscripción** (las claves de API no tienen cuota que mostrar). El applet de la barra requiere Cinnamon.

```bash
git clone https://github.com/fabiamdamaceno/ai-usage-monitor.git
cd ai-usage-monitor
```

**Con ayuda de una IA (lo más fácil):** abre Claude Code, Codex u otra IA de terminal en esta carpeta y pídele:

> Lee docs/instalar-com-ia.md e instálalo por mí. Háblame en español.

**Por tu cuenta:**

1. **En el PC:** ejecuta `scripts/install.sh`. Cada proveedor que tengas contratado debe terminar con `[ok]`; `[login]` indica que falta iniciar sesión en esa CLI. Ignora los que no uses.
2. **Para verlo,** en Cinnamon: Configuración del sistema → Applets → AI Usage Monitor → +, o ejecuta `~/.local/bin/ai-usage-window`. En GNOME y otros escritorios no hay applet: usa la ventana, aún sin probar ahí. Si algo no aparece, `~/.local/bin/ai-usage-daemon doctor` dice qué falta.
3. **En el móvil (opcional):** necesitas la misma cuenta de [Tailscale](https://tailscale.com/download) en ambos, además de JDK 17 a 21 y el Android SDK para compilar la app. Un comando a la vez:

```bash
scripts/setup_tailscale.sh              # publica el servicio solo para tus dispositivos
scripts/install_android.sh phone        # móvil por USB
~/.local/bin/ai-usage-daemon pair       # código QR que configura la app
```

Para actualizar: `git pull && scripts/install.sh`. La [guía completa](docs/instalar-com-ia.md) (en portugués) explica el reloj, la Raspberry Pi, los problemas comunes y [cómo desinstalar](docs/instalar-com-ia.md#desinstalar).

## Qué se ha probado

| Parte | Estado |
|---|---|
| Servicio, applet y ventana | En uso en Linux Mint 21 con Cinnamon |
| Móvil | En uso en un Galaxy M35. Otros con Android 9+ deberían funcionar |
| Reloj | En uso en un Galaxy Watch8 de 40 mm |
| Raspberry Pi | Aún sin probar en el dispositivo |

## Seguridad

- El servicio solo escucha en `127.0.0.1`. Tailscale lo lleva al móvil, con HTTPS, dentro de tu red privada.
- Toda lectura exige un token de 256 bits, guardado en un archivo que solo tu usuario puede leer.
- El proyecto no lee ni copia las credenciales de las CLI. Solo ejecuta sus comandos.

## Licencia

[MIT](LICENSE) © 2026 Fábiam Damaceno. Proyecto independiente, sin vínculo con OpenAI, Google, Anthropic ni Samsung.
