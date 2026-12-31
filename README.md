**English** · [Русский](README.ru.md) · [Deutsch](README.de.md)

# PogodaApp

Oh, great. Another weather app.

Yes. There are roughly nine hundred of them, and this one's author had several installed. None did quite what he wanted, so he did what any sensible person would not: he built his own. He is not a developer. The code is written by an AI; the author decides how everything should look and behave, and checks it on his own phone.

It is meant for Germany, runs on open data, and is used by the author and his friends. A personal project, not a product.

## What it looks like

<table>
<tr>
<td align="center"><img src="fastlane/metadata/android/de-DE/images/phoneScreenshots/1.jpg" width="260" alt="Home screen in rain: grey cloudy sky, drops on frosted glass, 9 degrees and an hourly strip with precipitation"></td>
<td align="center"><img src="fastlane/metadata/android/de-DE/images/phoneScreenshots/2.jpg" width="260" alt="Home screen at sunset: red and orange sky, the sun above painted mountains, 17 degrees"></td>
<td align="center"><img src="fastlane/metadata/android/de-DE/images/phoneScreenshots/3.jpg" width="260" alt="Home screen on a snowy night: dark sky, snowflakes, snow lying on the cards, minus 5 degrees"></td>
</tr>
<tr>
<td align="center">Rain on glass</td>
<td align="center">Clear sunset</td>
<td align="center">Snowy night</td>
</tr>
</table>

<table>
<tr>
<td align="center"><img src="fastlane/metadata/android/de-DE/images/phoneScreenshots/4.jpg" width="260" alt="Details tab: air quality, pollen, pressure, UV index and the path of the sun"></td>
<td align="center"><img src="fastlane/metadata/android/de-DE/images/phoneScreenshots/5.jpg" width="260" alt="Sun and Moon page: the sun arc, time until sunset and light for photography"></td>
<td align="center"><img src="fastlane/metadata/android/de-DE/images/phoneScreenshots/6.jpg" width="260" alt="Forecast tab: a summary in words and seven days with precipitation and temperatures"></td>
</tr>
<tr>
<td align="center">Details</td>
<td align="center">Sun and Moon</td>
<td align="center">Week forecast</td>
</tr>
</table>

<table>
<tr>
<td align="center"><img src="fastlane/metadata/android/de-DE/images/phoneScreenshots/8.jpg" width="260" alt="Home screen widget in three sizes: wide, strip and square"></td>
</tr>
<tr>
<td align="center">One widget, several sizes</td>
</tr>
</table>

## What it does

- **Weather as an environment.** A painted sky that follows the time of day and the actual weather, and a calm interface of frosted glass on top. Rain runs down the glass, fog and frost settle on it, drizzle looks like drizzle.
- **Four tabs:** Home, Details, Forecast, Map.
- **Details:** wind, UV index, pressure, humidity, cloud cover, air quality (European EAQI), pollen, sun and moon, and the light for photography (blue hour, golden hour, sunrise, sunset).
- **Official DWD warnings** with the usual levels and colours.
- **Map** with DWD data: clouds and rain, rain only, temperature, wind; a time scale with a play button.
- **Notifications:** current weather in the notification shade, temperature in the status bar, warnings, "rain soon", pollen, and an evening summary for tomorrow.
- **One home screen widget** that resizes from 1×1 up; the bigger it is, the more it shows. Sky, glass or no background.
- **Card fill:** glass with the sky shining through, or a solid light or dark panel for maximum legibility.
- **Updates:** the app checks GitHub for a new version once a day and can install it on request.
- Languages: Russian, German, English.
- If Android's battery saver or "remove animations" is on, the sky stands still and the effects are off.

## Data sources

| Data | Source | Licence / terms |
|---|---|---|
| Forecast | [Open-Meteo](https://open-meteo.com/) | [CC BY 4.0](https://open-meteo.com/en/licence), free for non-commercial use only |
| Air quality, pollen outside Germany (Europe) | CAMS ENSEMBLE model, delivered through [Open-Meteo](https://open-meteo.com/en/docs/air-quality-api) | [CC BY 4.0](https://open-meteo.com/en/licence) |
| Pollen in Germany, radar, map layers | [Deutscher Wetterdienst (DWD)](https://www.dwd.de/) | Datenbasis: Deutscher Wetterdienst (GeoNutzV) |
| Warnings, current observations | DWD, delivered through [Bright Sky](https://brightsky.dev/) | DWD terms apply to the data; Bright Sky code is MIT |
| Current weather outside Germany | Airport reports (METAR), [Aviation Weather Center, NOAA](https://aviationweather.gov/) | US government data, public domain |
| Place search | [Open-Meteo Geocoding](https://open-meteo.com/en/docs/geocoding-api), data from [GeoNames](https://www.geonames.org/) | CC BY 4.0 |
| Base map | [basemap.de](https://basemap.de/) | © GeoBasis-DE / BKG, CC BY 4.0 |

The app is not affiliated with or endorsed by DWD, Open-Meteo, GeoNames or BKG.

## Installation

Requires Android 16 or newer. The app has only been tested on the Pixel 6 Pro and Pixel 7; other phones are not guaranteed to work.

1. Open the [Releases](../../releases) page and download `PogodaApp-<version>.apk`.
2. Allow installing apps from this source when Android asks.
3. Install the file.

Android may also say that Google Play Protect does not know the app and offer to scan it. That is normal for an app outside Google Play: the file is new to Google, nothing more. Every release is signed with the same key, so updates install over the existing version.

It is more convenient to install through [Obtainium](https://github.com/ImranR98/Obtainium): add this repository's address and updates will arrive on their own. The app can also update itself (Settings → Updates).

## Good to know

- A forecast is only a forecast. Don't base decisions that affect life or safety on it; rely on the official DWD warnings.
- Warnings, "rain soon" and the radar map work only for Germany. Abroad, the app shows the forecast, air quality and, in Europe, pollen; what is not available for a place is hidden.
- The app is written by one person with the help of AI, so it has bugs. If something breaks, open an [issue](../../issues).

## Building from source

The project is written in Kotlin and built with Gradle. Developer notes (in Russian) are in [DEVELOPMENT.md](DEVELOPMENT.md).

```
./gradlew lintDebug testDebugUnitTest assembleDebug
```

Application ID: `io.github.dumahuch.pogodaapp`.
