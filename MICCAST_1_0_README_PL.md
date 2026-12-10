> **Wersja archiwalna.** Aktualna dokumentacja: [MicCast 1.1](MICCAST_README_PL.md). Ten dokument opisuje prototyp 1.0 i pozostaje wyłącznie do porównań.\n\n# MicCast 1.0 — mikrofon Pixel → Google Cast bez Google Home

MicCast powstał z [AriaCast](https://github.com/AriaCast/AriaCast-app) jako aplikacja do okazjonalnych, krótkich komunikatów głosowych w domu. **Nie wymaga utrzymywania sesji Cast pomiędzy komunikatami.**

## Funkcje

- Natywne Cast Streaming: mikrofon Androida → Opus 48 kHz, stereo → AES-CTR → UDP RTP/RTCP → Google Nest/Chromecast.
- Automatyczne wykrywanie przez mDNS wszystkich dostępnych głośników **i grup Google Cast**. Nie wpisujemy na sztywno nazw pokoi, urządzeń ani adresów IP.
- Jedno dotknięcie wybranego głośnika lub grupy rozpoczyna połączenie. Przy pierwszym użyciu Android prosi o zgodę na mikrofon.
- Na ekranie nadawania jest duży przycisk **STOP**, który kończy sesję, zwalnia mikrofon i wraca do listy.
- Wyszukiwanie po nazwie, gwiazdki do oznaczania ulubionych, automatyczne podnoszenie ostatnio używanych na górę listy.
- Transmisja kończy się również po przejściu do innej aplikacji / opuszczeniu ekranu nadawania.

## Instalacja na Androidzie

Wejdź w [Build MicCast 1.0 — Actions](https://github.com/piotrnie95/AriaCast-app/actions/workflows/build-miccast-final.yml), wybierz **udany build**, pobierz artefakt **MicCast-1.0-APK** i rozpakuj ZIP. Zainstaluj APK, włącz Wi-Fi i nadaj uprawnienie do mikrofonu przy pierwszym połączeniu.

Identyfikator aplikacji: `com.aria.ariacast.miccast`, odrębny od eksperymentalnych wariantów. Build zawiera plik APK `app-fdroid-debug.apk` podpisany standardowym kluczem debug wygenerowanym przez dany GitHub Actions runner. **Na ten moment to testowe wydanie v1.0, nie podpisana dystrybucja produkcyjna.** Kolejne buildy mogą mieć inny klucz debug; w takim wypadku trzeba odinstalować poprzednią wersję lub skonfigurować stały klucz podpisu w CI. Utrata danych aplikacji usuwa lokalne ulubione/ostatnie.

## Stan testów

Użytkownik potwierdził na Pixelu 9 Pro działający natywny strumień Opus do pojedynczego Google Nest oraz grup Cast, prawie niezauważalne opóźnienie i poprawne rozłączanie po STOP. **Interfejs v1.0** został skompilowany i sprawdzono manifest; nie był jeszcze przetestowany na fizycznym telefonie.

## Ograniczenia

- Moduł nie ma jeszcze retransmisji pakietów zgłoszonych przez RTCP NACK. Przy słabej sieci mogą wystąpić krótkie przerwy.
- Aktualna implementacja wymaga włączonego ekranu aplikacji podczas nadawania; po wyjściu transmisja zostaje zakończona.
- Standardowy mechanizm Cast Streaming nie służy do odbierania mikrofonu Google Nest; MicCast jest jednokierunkowy.
- Korzystaj z domowej, zaufanej sieci Wi-Fi i nie wyłączaj Play Protect, jeśli Android zablokuje instalator.

## Budowanie

Wynikowy APK jest budowany na GitHub Actions przez kolejno:
`make_miccast.py` → `make_miccast_streaming_probe.py` → `make_miccast_native_opus.py` → `make_miccast_final.py`.

Protokół i kod źródłowy bazują na repozytorium AriaCast (odpowiednie warunki licencji upstream pozostają w mocy). Rozbudowa protokołu Cast RTP/Opus jest nadal eksperymentalna.
