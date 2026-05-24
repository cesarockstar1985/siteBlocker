# siteBlocker

App Android minimalista para bloquear sitios de contenido para adultos mediante una VPN local que intercepta consultas DNS.

## Cómo funciona

La app levanta una **VPN local** (sin tráfico saliente a un servidor externo) que actúa como **servidor DNS** del teléfono:

1. Cada consulta DNS del sistema pasa por la app.
2. Si el dominio matchea la blocklist → responde **NXDOMAIN** ("dominio no existe").
3. Si no → reenvía la consulta a `1.1.1.1` (Cloudflare) y devuelve la respuesta.

El resto del tráfico (HTTP, HTTPS, etc.) sigue saliendo por la red normal — la VPN solo rutea el DNS virtual interno.

## Funcionalidades

- **Toggle ON/OFF** del bloqueo desde una pantalla minimalista.
- **PIN de seguridad** encriptado con `EncryptedSharedPreferences` (AES256 + Android Keystore).
- Para **desactivar** el bloqueo se requiere ingresar el PIN.
- Primera apertura → la app obliga a crear el PIN.
- **Protección de desinstalación** opcional vía Device Admin (Android bloquea la desinstalación directa mientras la app sea administrador del dispositivo).

## Stack

- Kotlin
- Android SDK 24+ (minSdk 24, targetSdk 36)
- AGP 9.2.1 con soporte Kotlin built-in
- `androidx.security:security-crypto` para almacenamiento encriptado
- `VpnService` + parseo de paquetes DNS a mano

## Estructura

```
app/src/main/java/com/example/siteblocker/
├── MainActivity.kt                 # Pantalla principal, toggle y flujo de PIN
├── PinActivity.kt                  # Crear / verificar PIN
├── PinManager.kt                   # Wrapper de EncryptedSharedPreferences
├── BlockerVpnService.kt            # VPN local + intercepción DNS
└── BlockerDeviceAdminReceiver.kt   # Receiver para protección de desinstalación
```

## Build

```bash
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Limitaciones conocidas

- **DoH / DoT lo evade**: navegadores configurados con DNS sobre HTTPS (puerto 443) no pasan por nuestra intercepción. Para tapar ese escape habría que bloquear también las IPs conocidas de servidores DoH.
- **Blocklist hardcodeada**: la lista de dominios bloqueados vive dentro del código fuente. Cambiar la lista requiere recompilar.
- **Device Admin no es infalible**: en modo seguro o tras un reset de fábrica la protección se evade. Aumenta la fricción para desinstalar, no la impide al 100%.
- **VPN apagada externamente**: si el usuario apaga la VPN desde *Ajustes → Red → VPN*, el switch de la app queda desincronizado hasta el próximo `onResume`.

## Licencia

Sin licencia definida (proyecto personal).