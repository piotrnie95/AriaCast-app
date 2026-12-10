# MicCast Live (Google Home) — eksperymentalna alternatywa

Ten moduł jest **osobną apką** obok MicCast i MicCast LL.

### Cel

Prawdziwy głos z mikrofonu Pixela przez systemowe udostępnianie dźwięku Androida, zamiast przesyłania WAV do odtwarzacza Google Cast (które ma 3–5 sekund opóźnienia).

MicCast Live wykorzystuje `AudioRecord` (mikrofon) i `AudioTrack` (wyjście MEDIA, zezwolenie na przechwytywanie dźwięku). Dźwięk przesyła **Google Home**, wykorzystując funkcję „Przesyłaj dźwięk” / „Cast my audio”. Nie implementujemy w tym module Cast Streaming RTP/Opus — jest to test użycia implementacji Google Play Services.

### Obsługa

1. Zainstaluj `miccast-mirror-debug.apk` z artefaktu `MicCast-Live-GoogleHome-APK` na GitHub Actions.
2. Otwórz **MicCast Live (test)** i przyznaj mikrofon.
3. Kliknij **Włącz mikrofon** (na chwilę usłyszysz swój głos na telefonie).
4. Otwórz **Google Home** przyciskiem w aplikacji.
5. Otwórz kafelek Nest (Kitchen/Bathroom) → **Przesyłaj dźwięk** → **Przesyłaj audio**.
6. Mów do Pixela, sprawdź opóźnienie klaśnięciem i porównaj z MicCast LL.
7. Zakończ nagrywanie przez **Zatrzymaj mikrofon** w aplikacji lub z powiadomienia, a w Google Home zatrzymaj Cast.

**Uwaga:** nie jest jeszcze potwierdzone, czy dana wersja Google Home na Pixelu przechwyci strumień `AudioTrack`, ani jakie będzie opóźnienie. Android/Google Play Services mogą zachowywać się inaczej między telefonami i modelami Nest. Jeśli nie słychać na Nest, sprawdź, czy przez „Przesyłaj audio” odtwarza się muzyka z telefonu; jeśli tak, oznacza to ograniczenie/przypadek kompatybilności przechwytywania.

**Sprzężenie:** z głośnika telefonu może wydobywać się Twój głos. Przed przesyłaniem zmniejsz głośność, stań z dala od głośnika Nest i przerwij próbę natychmiast, jeśli pojawi się pisk.

### Bezpieczeństwo

Aplikacja nie używa internetu bezpośrednio, nie odczytuje powiadomień i żąda tylko uprawnień mikrofonu oraz powiadomienia usługi na pierwszym planie. Audio jest przekazywane do systemowego wyjścia MEDIA, a ostateczny odbiornik jest kontrolowany przez Google Home. Przetestuj Play Protect; nie wyłączaj ochrony, jeśli APK będzie blokowany.
