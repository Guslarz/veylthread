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
