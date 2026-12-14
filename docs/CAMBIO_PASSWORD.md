# Cambio de contraseña con sesión activa

Nuevo endpoint para que un usuario autenticado cambie su contraseña pidiendo la actual. Distinto del flujo de "olvidé mi contraseña" (`/auth/request-password-reset` + `/auth/reset-password`), que no requiere sesión.

## `POST /auth/change-password`

**Requiere JWT** (`Authorization: Bearer <token>`).

### Request

```json
{
  "currentPassword": "ViejaSecreta123!",
  "newPassword": "NuevaSecreta456!"
}
```

### Response (200)

```json
{ "message": "Password changed successfully" }
```

## Qué pasa con las sesiones

- **La sesión actual (access token) sigue viva** hasta que expire naturalmente (hasta 1h) — no se revoca el access token con el que se hizo la petición.
- **Todos los refresh tokens del usuario se revocan** al cambiar la contraseña (todas las demás sesiones/dispositivos quedan deslogueados en su próximo intento de refrescar token; tendrán que volver a iniciar sesión).
- Se envía un correo de confirmación (sin la contraseña ni el hash) a modo de alerta de seguridad.

## Errores

| Situación | HTTP | `code` |
|---|---|---|
| Sin token / token inválido | 401 | — (igual que cualquier ruta protegida) |
| Contraseña actual incorrecta | 401 | `CURRENT_PASSWORD_INCORRECT` |
| Cuenta solo-Google (sin contraseña local) | 400 | `PASSWORD_NOT_SET` |
| Nueva contraseña igual a la actual | 400 | — (mensaje genérico de datos inválidos) |
| Nueva contraseña no cumple la política (8-128 chars, mayúscula, minúscula, dígito, símbolo, sin espacios) | 400 | — (mismo validador que registro/reset) |
| Más de 5 intentos con contraseña actual incorrecta en 15 minutos | 429 | `TOO_MANY_ATTEMPTS` |

El mensaje de "contraseña actual incorrecta" es siempre el mismo texto (`Current password is incorrect`), para no dar pistas adicionales.

## Qué debe hacer el frontend

1. Mostrar el formulario de cambio de contraseña solo cuando el usuario tiene sesión (no es el flujo de "olvidé mi contraseña").
2. Si la cuenta es de Google (sin contraseña local) y llega `PASSWORD_NOT_SET`, mostrar un mensaje explicando que esa cuenta no tiene contraseña propia (inició sesión con Google) y ocultar/deshabilitar el formulario para esas cuentas si es posible saberlo de antemano.
3. Tras un cambio exitoso: informar al usuario que sus demás sesiones/dispositivos fueron cerrados y seguirán con sesión solo en el dispositivo actual.
4. Si llega `TOO_MANY_ATTEMPTS` (429), mostrar un mensaje de "demasiados intentos, espera unos minutos" sin dar detalles de cuántos intentos quedan.
5. No loguear ni mostrar `currentPassword`/`newPassword` en ninguna parte (ni siquiera en herramientas de debug del frontend).
