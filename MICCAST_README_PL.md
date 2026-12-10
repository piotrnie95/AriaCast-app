# MicCast 1.2 — mikrofon Android → Google Nest / Chromecast

**MicCast** to aplikacja do krótkich komunikatów na głośniki i grupy Google Cast, zbudowana na bazie otwartego [AriaCast](https://github.com/AriaCast/AriaCast-app). Nie wymaga Google Home, przechwytywania całego ekranu ani utrzymywania aktywnej transmisji między komunikatami.

## Działanie

1. Otwórz MicCast na telefonie połączonym z tą samą siecią co głośniki.
2. Dotknij głośnika lub grupy na liście. Nadawanie uruchamia się automatycznie (przy pierwszym użyciu Android prosi o dostęp do mikrofonu).
3. Powiedz komunikat i naciśnij **STOP**. MicCast zwalnia mikrofon i kończy sesję Cast.

Wersja 1.2 ma wyszukiwarkę, ulubione i ostatnio używane urządzenia. Na ekranie nadawania znajdują się **animowane słupki poziomu głosu** reagujące na mikrofon, **licznik czasu** oraz jeden przycisk STOP. Animacja korzysta z chwilowej głośności, nie nagrywa dodatkowych plików i nie wpływa na pakiety Opus. Przy wykrywaniu przez mDNS identyfikuje cele po stabilnym **Google Cast TXT id**, nie adresie IP, więc po zmianie adresu DHCP nie tracisz przypiętych ulubionych. Wspiera też starsze ulubione identyfikowane nazwą w MicCast 1.0.

### Protokół

Pixel/Android `AudioRecord` (48 kHz mono) → Opus (48 kHz, stereo) → AES-CTR → Google Cast Streaming RTP (UDP) → głośnik albo natywna grupa Cast. Aplikacja uzgadnia transmisję przez CastV2 (TLS, port 8009), a następnie wysyła RTP i podstawowe raporty RTCP. Żaden dźwięk nie przechodzi przez zewnętrzny serwer MicCast. To **jednokierunkowa** transmisja na urządzenie odbiorcze; nie odczytuje mikrofonów Google Nest.

Implementacja pozostaje eksperymentalna. Nie ma jeszcze retransmisji utraconych pakietów RTCP NACK i nie została przetestowana na wszystkich modelach urządzeń. CastV2 używa lokalnego TLS z certyfikatem urządzenia, ale obecna implementacja nie weryfikuje tożsamości takiego certyfikatu — używaj MicCast tylko w zaufanej sieci lokalnej.

## Zweryfikowane

Testy użytkownika na Pixelu 9 Pro (grudzień 2026):
- Google Nest jako pojedynczy odbiornik — działa.
- Grupa Google Cast — działa.
- Opóźnienie odczuwalne jako prawie niezauważalne.
- STOP kończy sesję i przywraca normalne działanie głośnika.

**Te testy dotyczyły nadajnika prototypowego. Interfejs MicCast 1.2 wymaga oddzielnego testu na telefonie.** Kompilacja w CI nie zastępuje testu sprzętowego.

## Pobieranie i instalacja

W GitHub Actions wybierz **[Build MicCast 1.2](https://github.com/piotrnie95/AriaCast-app/actions/workflows/build-miccast-final.yml)**, otwórz udany build, pobierz artefakt `MicCast-1.2-APK`, rozpakuj ZIP i zainstaluj plik APK.

Identyfikator pakietu debug i release jest taki sam: `com.aria.ariacast.miccast`. Wersja 1.2 ma kod wersji 120. Build debug ma w nazwie `-test`.

**Uwaga dotycząca podpisu:** APK z Actions w trybie debug otrzymuje efemeryczny klucz debug. Android może odmówić aktualizacji wersji 1.0 lub kolejnej wersji testowej podpisanej innym kluczem. Wtedy trzeba odinstalować poprzednią aplikację (co usuwa lokalne ulubione). Dla ciągłych aktualizacji docelowo stosuj podpisane release z tym samym kluczem.

## Podpisana wersja dla wydawcy (bez ujawniania klucza)

W repozytorium istnieje ręczny workflow `MicCast signed release (manual)`. **Nie uruchomi się prawidłowo**, dopóki właściciel repozytorium nie skonfiguruje swoich czterech sekretów GitHub Actions:

| Sekret | Co zawiera |
|---|---|
| `MICCAST_KEYSTORE_BASE64` | zakodowaną Base64 zawartość keystore `.jks` |
| `MICCAST_STORE_PASSWORD` | hasło keystore |
| `MICCAST_KEY_ALIAS` | nazwę aliasu klucza |
| `MICCAST_KEY_PASSWORD` | hasło klucza |

Klucz przygotuj lokalnie i zachowaj bezpieczną kopię poza GitHubem. Przykład utworzenia keystore (uruchom na własnym komputerze, wybierając własne hasło):

```bash
keytool -genkeypair -v -keystore miccast-release.jks -alias miccast \
  -keyalg RSA -keysize 3072 -validity 10000 \
  -dname "CN=MicCast, O=Personal, C=PL"
```

Zakoduj plik lokalnie (PowerShell):

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("miccast-release.jks"))
```

Wklej Base64 **wyłącznie** do `Settings → Secrets and variables → Actions → New repository secret` na GitHubie. Nie przesyłaj pliku keystore ani haseł w czacie, issue czy do repozytorium.

Potem wybierz `Actions → MicCast signed release (manual) → Run workflow`. Domyślnie workflow **tylko buduje i udostępnia podpisany plik w artefaktach**, bez publikowania GitHub Release. Opcja `publish=true` przygotowuje *szkic* (draft) wydania po wykonaniu testów na sprzęcie; publikacja szkicu jest osobnym świadomym działaniem właściciela. GitHub automatycznie usuwa materiał klucza z maszyny po ukończeniu pracy. Nie gub keystore — utrata klucza uniemożliwi aktualizację aplikacji pod tym samym identyfikatorem.

## Budowanie i testy

Wymaga JDK 17 oraz Android SDK 36, NDK 27.1 i CMake 3.22.1. Gotowy workflow robi:

```bash
python3 make_miccast.py .
python3 make_miccast_streaming_probe.py .
python3 make_miccast_native_opus.py .
python3 make_miccast_final.py .
./gradlew :app:testFdroidDebugUnitTest --tests com.aria.ariacast.miccast.MicCastTargetIdentityTest
./gradlew :app:assembleFdroidDebug
```

Pliki `final_ui/` są źródłami nałożonymi przez `make_miccast_final.py`. Testy obejmują identyfikację urządzeń, migrację ulubionych, kolejność i wyszukiwanie grup. Pozostałe moduły AriaCast pozostają w źródłach forka, ale MicCast ma własną, uproszczoną aktywność startową.

## Bezpieczeństwo i prywatność

- Mikrofon jest używany tylko podczas aktywnego nadawania; przejście do innej aplikacji kończy sesję.
- Brak konta i usług chmurowych MicCast; preferencje są lokalne.
- Używa uprawnień mikrofonu i sieci. Nie wymaga dostępu do powiadomień ani uprawnień telefonu.
- Zewnętrzny odbiornik (Google Cast) może oczywiście przetwarzać odbierany strumień zgodnie z oprogramowaniem urządzenia.
- Głos jest przesyłany w ramach zaufanej sieci domowej. Nie traktuj go jako kanału transmisji do zastosowań krytycznych.

## Autorstwo i licencja

To **pochodna AriaCast**, a nie oficjalne wydanie AriaCast. Oryginalny projekt: [AriaCast/AriaCast-app](https://github.com/AriaCast/AriaCast-app), licencja **GNU GPL-3.0**. MicCast zachowuje tę licencję i dostarcza pełny tekst w [LICENSE.md](LICENSE.md). Zmiany implementujące Cast Streaming, tryb mikrofonu, uproszczony interfejs i konfigurację builda są oznaczone w historii Git.

Przy analizie formatu Cast RTP i AES-CTR korzystano z kodu/referencji [chromiacast](https://github.com/pronkproject/chromiacast) (MIT) oraz projektu [Open Screen](https://github.com/chromium/openscreen).

MicCast nie jest produktem Google ani AriaCast; marki Google Cast, Chromecast i Nest należą do ich właścicieli.
