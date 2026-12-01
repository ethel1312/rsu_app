# RSU App Móvil

Aplicación Android del sistema RSU para consultar información de recolección y visualizar rutas en el mapa.

## API y servidor

La app consume la API Laravel del [proyecto web RSU](https://github.com/ethel1312/rsu_project/tree/Walt). Las rutas de la app móvil están bajo `/api/mobile` y sus controladores están en ese repositorio, dentro de `app/Http/Controllers/Mobile`.

La API está publicada en Railway en:

```text
https://rsuproject-production.up.railway.app
```

La guía para desplegar la API y configurar su base de datos está en [`docs/app-movil.md`](https://github.com/ethel1312/rsu_project/blob/Walt/docs/app-movil.md) del repositorio web. El servicio Railway configurado actualmente publica la API móvil; la app Android se distribuye por separado como APK.

## Requisitos

- Android Studio (versión reciente).
- JDK 11 o el JDK incluido/recomendado por Android Studio.
- Android SDK Platform 35.
- Un emulador Android o un teléfono con Android 7.0 (API 24) o posterior.

## Abrir y ejecutar

1. Clona este repositorio y abre la carpeta `rsu_app` desde Android Studio.
2. Espera a que Gradle termine la sincronización.
3. Selecciona un emulador o conecta un teléfono con la depuración USB habilitada.
4. Ejecuta la configuración `app` desde Android Studio.

La dirección predeterminada de la API está configurada en `app/src/main/java/com/example/rsu_app_movile/MobileApi.kt`. Para usar otro servidor, actualiza esa dirección base (sin añadir `/api`) y vuelve a compilar la aplicación.

## Generar APK para instalar o distribuir

Desde la carpeta raíz del proyecto, ejecuta en Windows:

```powershell
\.\gradlew.bat assembleDebug
```

El APK de prueba se genera en:

```text
app/build/outputs/apk/debug/app-debug.apk
```

Para generar una versión de lanzamiento, en Android Studio selecciona **Build > Generate Signed Bundle / APK** y sigue el asistente para crear o seleccionar una clave de firma. No publiques ni subas la clave privada de firma al repositorio.

## Tecnologías

- Kotlin
- Jetpack Compose y Material 3
- Gradle Kotlin DSL
- osmdroid / OpenStreetMap

## Configuración local

`local.properties` contiene la ruta al Android SDK de cada computadora y no debe subirse al repositorio. El archivo está excluido mediante `.gitignore`.
