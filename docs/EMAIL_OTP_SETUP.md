# Verificación de correo real en Kuro (código exclusivo al dueño del correo)

Para que el código de 6 dígitos llegue **únicamente** a la bandeja de entrada real del correo y nunca se muestre en el teléfono ni dentro del APK, Kuro usa un pequeño servidor intermedio gratuito (**Cloudflare Worker + Resend + Cloudflare KV**).

Las claves privadas (`RESEND_API_KEY`, `FROM_EMAIL`, `OTP_PEPPER`) viven **solo** en Cloudflare. La app nunca guarda ni pide claves API.

## 1. Crear cuenta en Resend (gratis)

1. Crea una cuenta en [resend.com](https://resend.com).
2. Verifica tu dominio o correo remitente (por ejemplo `no-reply@tudominio.com`).
3. En **API Keys**, genera una clave nueva (`RESEND_API_KEY`) y guárdala en un lugar seguro.

## 2. Crear almacenamiento temporal en Cloudflare KV

1. Entra a tu panel de Cloudflare → **Storage & Databases** → **KV**.
2. Crea un namespace llamado `OTP_KV`.

## 3. Desplegar el Worker

1. En Cloudflare → **Workers & Pages** → **Create** → **Create Worker**.
2. Copia y pega el contenido completo de `docs/email-otp-worker.js` en el editor del Worker y pulsa **Deploy**.
3. En la configuración del Worker (**Settings → Bindings**), vincula el namespace KV:
   - Variable name: `OTP_KV`
   - KV namespace: `OTP_KV`
4. En **Settings → Variables and Secrets**, agrega:
   - `RESEND_API_KEY` (tipo **Secret**): tu clave de Resend.
   - `FROM_EMAIL` (tipo **Secret** o **Text**): por ejemplo `Kuro <no-reply@tudominio.com>`.
   - `OTP_PEPPER` (tipo **Secret**, recomendado): cualquier cadena aleatoria larga (32+ caracteres).
5. Copia la URL pública HTTPS del Worker (por ejemplo `https://kuro-otp.tu-usuario.workers.dev`).

## 4. Conectar la URL en Kuro

Tienes dos opciones (solo usas la **URL HTTPS pública**, nunca una clave API):

### Opción A: Directamente en la app
1. Abre **Ajustes → Cuenta** (o el diálogo de cuenta en el inicio).
2. En **Servidor de verificación de correo (HTTPS)** pega tu URL `https://...workers.dev` y pulsa **Guardar servidor**.

### Opción B: Fijarla al compilar el APK
Pasa la propiedad de Gradle o variable de entorno `KURO_EMAIL_OTP_ENDPOINT`:

```bash
./gradlew assembleRelease -PKURO_EMAIL_OTP_ENDPOINT=https://kuro-otp.tu-usuario.workers.dev
```

En GitHub Actions, puedes guardarla como variable del repositorio `KURO_EMAIL_OTP_ENDPOINT` y pasarla al comando de compilación.

## Seguridad incluida

- Sin notificaciones locales ni `mailto:`: el código solo se envía al correo real del usuario.
- Verificación obligatoria para **crear cuenta**, **iniciar sesión** y **cambiar de perfil guardado**.
- El código dura 10 minutos, es de un solo uso, tiene máximo 5 intentos y espera mínima de 30 s entre reenvíos.
- En el servidor solo se guarda el hash con sal del código (nunca el código en texto plano ni en la respuesta HTTP).
