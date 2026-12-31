[English](README.md) · [Русский](README.ru.md) · **Deutsch**

# PogodaApp

Ach was, noch eine Wetter-App.

Ja. Davon gibt es ungefähr neunhundert, und auf dem Handy des Autors waren mehrere installiert. Keine tat ganz das, was er wollte, also machte er, was kein vernünftiger Mensch tun würde: Er baute sich eine eigene. Er ist kein Entwickler. Den Code schreibt eine KI; der Autor entscheidet, wie alles aussehen und sich verhalten soll, und probiert es auf seinem eigenen Handy aus.

Die App ist für Deutschland gedacht, läuft auf offenen Daten und wird vom Autor und seinen Freunden benutzt. Ein privates Projekt, kein Produkt.

## So sieht es aus

<table>
<tr>
<td align="center"><img src="fastlane/metadata/android/de-DE/images/phoneScreenshots/1.jpg" width="260" alt="Startseite bei Regen: grauer Wolkenhimmel, Tropfen auf mattem Glas, 9 Grad und Stundenleiste mit Niederschlag"></td>
<td align="center"><img src="fastlane/metadata/android/de-DE/images/phoneScreenshots/2.jpg" width="260" alt="Startseite bei Sonnenuntergang: rot-oranger Himmel, Sonne über gezeichneten Bergen, 17 Grad"></td>
<td align="center"><img src="fastlane/metadata/android/de-DE/images/phoneScreenshots/3.jpg" width="260" alt="Startseite bei Schnee in der Nacht: dunkler Himmel, Schneeflocken, Schnee auf den Karten, minus 5 Grad"></td>
</tr>
<tr>
<td align="center">Regen auf Glas</td>
<td align="center">Klarer Sonnenuntergang</td>
<td align="center">Verschneite Nacht</td>
</tr>
</table>

<table>
<tr>
<td align="center"><img src="fastlane/metadata/android/de-DE/images/phoneScreenshots/4.jpg" width="260" alt="Details: Luftqualität, Pollen, Luftdruck, UV-Index und Sonnenverlauf"></td>
<td align="center"><img src="fastlane/metadata/android/de-DE/images/phoneScreenshots/5.jpg" width="260" alt="Seite Sonne und Mond: Sonnenbogen, Zeit bis zum Sonnenuntergang und Licht zum Fotografieren"></td>
<td align="center"><img src="fastlane/metadata/android/de-DE/images/phoneScreenshots/6.jpg" width="260" alt="Prognose: Zusammenfassung in Worten und sieben Tage mit Niederschlag und Temperaturen"></td>
</tr>
<tr>
<td align="center">Details</td>
<td align="center">Sonne und Mond</td>
<td align="center">Wochenprognose</td>
</tr>
</table>

<table>
<tr>
<td align="center"><img src="fastlane/metadata/android/de-DE/images/phoneScreenshots/8.jpg" width="260" alt="Widget auf dem Startbildschirm in drei Größen: breit, Streifen und Quadrat"></td>
</tr>
<tr>
<td align="center">Ein Widget, verschiedene Größen</td>
</tr>
</table>

## Was sie kann

- **Wetter als Umgebung.** Ein gemalter Himmel, der Tageszeit und tatsächlichem Wetter folgt, darüber eine ruhige Oberfläche aus Milchglas. Regen läuft am Glas herunter, Nebel und Frost setzen sich darauf, Nieselregen sieht aus wie Nieselregen.
- **Vier Tabs:** Start, Details, Vorhersage, Karte.
- **Details:** Wind, UV-Index, Luftdruck, Luftfeuchtigkeit, Bewölkung, Luftqualität (europäischer EAQI), Pollen, Sonne und Mond sowie das Licht zum Fotografieren (blaue Stunde, goldene Stunde, Sonnenauf- und -untergang).
- **Amtliche DWD-Warnungen** mit den gewohnten Stufen und Farben.
- **Karte** mit DWD-Daten: Wolken und Regen, nur Regen, Temperatur, Wind; dazu eine Zeitleiste mit Abspielknopf.
- **Benachrichtigungen:** aktuelles Wetter im Benachrichtigungsbereich, Temperatur in der Statusleiste, Warnungen, „bald Regen“, Pollen und eine Abendübersicht für morgen.
- **Ein Widget** für den Startbildschirm, das sich ab 1×1 beliebig aufziehen lässt: Je größer, desto mehr zeigt es. Hintergrund: Himmel, Glas oder keiner.
- **Kartenfüllung:** Glas, durch das der Himmel scheint, oder eine feste helle oder dunkle Fläche für maximale Lesbarkeit.
- **Updates:** Die App schaut einmal am Tag auf GitHub nach einer neuen Version und installiert sie auf Wunsch selbst.
- Sprachen: Russisch, Deutsch, Englisch.
- Ist in Android der Energiesparmodus an oder sind Animationen abgeschaltet, steht der Himmel still und die Effekte entfallen.

## Datenquellen

| Daten | Quelle | Lizenz / Bedingungen |
|---|---|---|
| Vorhersage | [Open-Meteo](https://open-meteo.com/) | [CC BY 4.0](https://open-meteo.com/en/licence), nur für nicht-kommerzielle Nutzung kostenlos |
| Luftqualität, Pollen außerhalb Deutschlands (Europa) | Modell CAMS ENSEMBLE, geliefert über [Open-Meteo](https://open-meteo.com/en/docs/air-quality-api) | [CC BY 4.0](https://open-meteo.com/en/licence) |
| Pollen in Deutschland, Radar, Kartenebenen | [Deutscher Wetterdienst (DWD)](https://www.dwd.de/) | Datenbasis: Deutscher Wetterdienst (GeoNutzV) |
| Warnungen, aktuelle Beobachtungen | DWD, geliefert über [Bright Sky](https://brightsky.dev/) | Für die Daten gelten die DWD-Bedingungen; Bright-Sky-Code unter MIT |
| Aktuelles Wetter außerhalb Deutschlands | Flughafenmeldungen (METAR), [Aviation Weather Center, NOAA](https://aviationweather.gov/) | Daten der US-Regierung, gemeinfrei |
| Ortssuche | [Open-Meteo Geocoding](https://open-meteo.com/en/docs/geocoding-api), Daten von [GeoNames](https://www.geonames.org/) | CC BY 4.0 |
| Grundkarte | [basemap.de](https://basemap.de/) | © GeoBasis-DE / BKG, CC BY 4.0 |

Die App steht in keiner Verbindung zu DWD, Open-Meteo, GeoNames und BKG und wird von ihnen nicht unterstützt.

## Installation

Benötigt Android 16 oder neuer. Die App wurde nur auf dem Pixel 6 Pro und dem Pixel 7 getestet; auf anderen Geräten ist die Funktion nicht garantiert.

1. Öffne die Seite [Releases](../../releases) und lade die Datei `PogodaApp-<Version>.apk` herunter.
2. Erlaube die Installation von Apps aus dieser Quelle, wenn Android danach fragt.
3. Installiere die Datei.

Möglicherweise meldet Android zusätzlich, dass Google Play Protect die App nicht kennt, und bietet an, sie zu prüfen. Bei einer App außerhalb von Google Play ist das normal: Google hat die Datei schlicht noch nie gesehen. Jede Version ist mit demselben Schlüssel signiert, deshalb lassen sich Updates über die installierte Version einspielen.

Bequemer geht es über [Obtainium](https://github.com/ImranR98/Obtainium): Füge die Adresse dieses Repositorys hinzu, dann kommen die Updates von allein. Die App kann sich auch selbst aktualisieren (Einstellungen → „Updates“).

## Gut zu wissen

- Eine Vorhersage bleibt eine Vorhersage. Triff auf dieser Grundlage keine Entscheidungen, von denen Leben oder Sicherheit abhängen; verlasse dich auf die amtlichen DWD-Warnungen.
- Warnungen, „bald Regen“ und die Radarkarte funktionieren nur für Deutschland. Im Ausland zeigt die App Vorhersage, Luftqualität und in Europa Pollen; was es für einen Ort nicht gibt, wird ausgeblendet.
- Die App wird von einer einzelnen Person mit Hilfe von KI geschrieben, daher enthält sie Fehler. Wenn etwas nicht funktioniert, eröffne ein [Issue](../../issues).

## Aus dem Quellcode bauen

Das Projekt ist in Kotlin geschrieben und wird mit Gradle gebaut. Entwicklernotizen (auf Russisch): [DEVELOPMENT.md](DEVELOPMENT.md).

```
./gradlew lintDebug testDebugUnitTest assembleDebug
```

Anwendungs-ID: `io.github.dumahuch.pogodaapp`.
