# Praca nad Veylthread

## Od zgłoszenia do zmiany

Zgłoszenie GitHub Issues to krótki opis problemu lub pożądanego efektu, z najważniejszym kontekstem. Gdy zaczynasz nad nim pracować, dodaj lub zaktualizuj właściwą specyfikację w [docs/spec/](docs/spec/). Zapisz oczekiwane zachowanie i sprawdzalne kryteria akceptacji. Zmieniaj dokumentację użytkownika, jeśli zmieniają się kroki instalacji, obsługi lub aktualizacji. W PR powiąż issue, specyfikację i wykonane sprawdzenia.

Specyfikacja [MVP](docs/spec/mvp.md) jest podstawą pierwszego, uzgodnionego zakresu projektu. Kolejne specyfikacje powstają w ramach pracy nad odpowiednimi zgłoszeniami. Skille repozytorium znajdują się w [.agents/skills/](.agents/skills/).

## Weryfikacja lokalna

Wymagane są Linux, Go 1.26.12 do serwera i JDK 17 LTS do Androida. Android SDK wymaga pakietów `platforms;android-37.0` i `build-tools;36.0.0`. Gradle Wrapper wybiera wersję Gradle. Ustaw `ANDROID_HOME` lub wskaż SDK w `android/local.properties`.

```sh
(cd server && go vet ./... && go test -race ./...)
scripts/build-server.sh
(cd android && ./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug)
```

Debug APK znajdziesz w `android/app/build/outputs/apk/debug/`, a archiwa serwera w `dist/`. Debug APK ma oddzielny identyfikator pakietu i może współistnieć z wydaniem. Scenariusz odbioru na urządzeniach jest w [specyfikacji MVP](docs/spec/mvp.md#kryteria-odbioru).

## GitHub i pierwsze wydanie

1. Utwórz repozytorium na GitHubie, opublikuj `master` i włącz Issues oraz Actions. Jeżeli włączasz ochronę gałęzi, sprawdzenie `verify` może być wymagane przy scalaniu.
2. Wygeneruj klucz APK raz, przed pierwszym wydaniem. Użyj JDK i polecenia poniżej albo wybierz **Build → Generate Signed Bundle / APK → APK → Create new** w Android Studio. Zachowaj kopię magazynu kluczy i haseł w bezpiecznym miejscu. Dla PKCS12 użyj tego samego hasła magazynu i klucza.

   ```sh
   keytool -genkeypair -storetype PKCS12 -keystore veylthread-release.p12 \
     -alias veylthread -keyalg RSA -keysize 3072 -validity 10000
   ```

3. W **Settings → Secrets and variables → Actions** dodaj `ANDROID_KEYSTORE_BASE64`, `ANDROID_STORE_PASSWORD`, `ANDROID_KEY_ALIAS` i `ANDROID_KEY_PASSWORD`. Pierwszy sekret to zawartość pliku klucza zakodowana w Base64. Jeśli używasz GitHub CLI, możesz przekazać ją bez wypisywania na ekran. Wykonaj to w wybranym repozytorium GitHub.

   ```sh
   base64 -w0 veylthread-release.p12 | gh secret set ANDROID_KEYSTORE_BASE64
   ```

4. W **Actions → Release → Run workflow** wybierz gałąź `master` i ustaw `bump` na `patch`, `minor` (domyślnie) lub `major`. Workflow podbija najwyższy poprawny tag wersji w repozytorium. Jeśli tagów wersji jeszcze nie ma, liczy od `v0.0.0`, więc domyślny wybór daje `v0.1.0`.
5. GitHub Actions uruchamia `verify`, podpisuje APK, buduje serwer ARM64 i ARMv7 oraz tworzy sumy kontrolne. Po udanym budowaniu zapisuje nowy tag, a następnie publikuje pliki w GHCR oraz GitHub Releases. Uprawnienie `packages: write` musi być dostępne dla tokena workflow. Przy publicznej dystrybucji zmień widoczność pakietu GHCR po pierwszej publikacji. Jest ustawiana niezależnie od widoczności repozytorium.

Tag jest źródłem wersji klienta i serwera. Numer Androida to `MAJOR * 1000000 + MINOR * 1000 + PATCH + 1`. Skrypt [version.sh](scripts/version.sh) pilnuje formatu i zakresu.

Ten sam klucz trzeba zachować przez kolejne aktualizacje. Po pierwszym wydaniu sprawdź instalację, a po następnym aktualizację na telefonie oraz pobranie z GHCR bez logowania, jeśli pakiet ma być publiczny.
