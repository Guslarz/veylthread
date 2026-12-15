# Pierwsza wersja Veylthread

Telefon z Androidem steruje pulpitem Raspberry Pi w tej samej sieci IP. Konfiguracja odbiorowa to Raspberry Pi 5 z Raspberry Pi OS Desktop oraz Android 17.

## Zachowanie

- Użytkownik podaje adres IP lub nazwę hosta oraz kod skopiowany z Pi. Telefon weryfikuje tożsamość serwera i pamięta konfigurację po udanym parowaniu. Serwer przyjmuje jedną aktywną sesję.
- Touchpad przesuwa kursor. Stuknięcie jednym palcem klika lewym przyciskiem, dwoma palcami prawym. Przesunięcie dwoma palcami przewija pionowo. Przytrzymanie palca przed ruchem rozpoczyna przeciąganie do chwili puszczenia.
- Klawiatura korzysta z klawiatury systemowej z dodatkowym paskiem klawiszy i przełączalnymi modyfikatorami. Na Pi wybiera się układ **Polish** (XKB `pl`, domyślny wariant). Zakres tekstu to drukowalne ASCII, polskie litery, nowa linia i tabulator. Znaki spoza zakresu sygnalizuje telefon.
- Zerwanie połączenia, uśpienie aplikacji lub przełączenie ekranu podczas przeciągania zwalnia przytrzymane przyciski. Po rozłączeniu przycisk „Połącz” korzysta z zapamiętanej konfiguracji.
- Serwer uruchamia się jako dedykowany użytkownik systemowy i korzysta z wirtualnego urządzenia wejścia. Instalacja obejmuje usługę systemd, regułę udev i skrypt ustawiający uprawnienia.

## Kryteria odbioru

1. Sparuj telefon z Pi. Zmieniony odcisk certyfikatu lub sekret powoduje odrzucenie połączenia. Drugie połączenie z poprawnym kodem zgłasza zajętą sesję.
2. Przetestuj wszystkie gesty na pulpicie. Zerwij połączenie w trakcie przeciągania i sprawdź, czy połączenie można wznowić bez zablokowanego przycisku.
3. W edytorze wpisz `Zażółć gęślą jaźń! 123`, usuń znak i sprawdź strzałki, Tab, Enter oraz Ctrl+A.
4. Uruchom serwer ponownie, połącz zapisany telefon i powtórz próbę. Zainstaluj nowszy APK podpisany tym samym kluczem i sprawdź, czy parowanie przetrwało.
5. Uruchom `verify` dla PR-a. Po zatwierdzeniu wydania pobierz APK i paczkę serwera z tego samego tagu i porównaj SHA-256 z plikiem z wydania.

Kontrakt między klientem i serwerem opisuje [protokół v1](protocol-v1.md). Aktualne zachowanie ekranu Keyboard i jego kryteria odbioru opisuje [specyfikacja trybów Keyboard](protocol-v1.md#tryby-keyboard-w-aplikacji-android).

## Rozdzielenie logiki klienta od interfejsu

Po zmianie ze [zgłoszenia #1](https://github.com/Guslarz/veylthread/issues/1) obowiązują powyższe kryteria odbioru i kontrakt protokołu v1. Compose odpowiada za renderowanie, obsługę zdarzeń Androida i przekazywanie poleceń użytkownika. Logika sesji, zapis parowania, kodowanie protokołu oraz przetwarzanie wejścia mają granice pozwalające testować je bez uruchamiania interfejsu.

Grupa Gradle to `com.guslarz.veylthread`. Pakiety Kotlin są zorganizowane według funkcjonalności pod `com.guslarz.veylthread.android`, a ścieżka modułu Go to `guslarz.com/veylthread/server`. APK wydania ma identyfikator `com.guslarz.veylthread`, a APK debugowania `com.guslarz.veylthread.debug`. Przejście z wcześniejszego APK o identyfikatorze `io.veylthread.android` lub `io.veylthread.android.debug` wymaga ponownego parowania. Aktualizacja między wersjami o tym samym identyfikatorze, podpisanymi tym samym kluczem, zachowuje zapisane parowanie.

1. W testach JVM podstaw magazyn parowania i transport. Sprawdź odrzucanie niepoprawnych danych, przejście do stanu połączonego i zapis adresu z kodem dopiero po `ready`, ponowne połączenie z zapisanymi danymi oraz zatrzymanie bieżącej sesji przy rozłączeniu.
2. W testach JVM przekaż próbki klawiatury i touchpada do logiki wejścia. Sprawdź polskie znaki, usuwanie i jednokrotne użycie modyfikatorów oraz typy i zakresy poleceń dla stuknięcia, ruchu, przewijania i przeciągania, w tym zwolnienie przycisku po przerwaniu gestu.
3. W testach JVM sprawdź nazwy i pola komunikatów wejścia, kodowanie UTF-8 i limit 4096 bajtów razem z LF. Uruchom testy serwera, testy JVM Androida, lint i budowanie. Przy odbiorze na urządzeniach zastosuj dotychczasowe scenariusze parowania, gestów, klawiatury i ponownego połączenia.
4. Sprawdź identyfikatory obu wariantów APK i nazwę aktywności startowej w scalonych manifestach.
