# Protokół v1

TCP na porcie 47717 z TLS 1.3. Kod parowania to 75 znaków Base64 URL-safe bez dopełnienia. Dekoduje się do 32 bajtów SHA-256 certyfikatu DER i 24 losowych bajtów sekretu. Klient sprawdza certyfikat w trakcie handshake i dopiero potem wysyła sekret. Regeneracja konfiguracji Pi unieważnia kod i zapisane parowania.

Komunikat to obiekt JSON w UTF-8 zakończony LF, maksymalnie 4096 bajtów razem z LF. Nazwy klawiszy są niezależne od platformy. Wartości są następujące.

| Kierunek | Typ | Pola |
|---|---|---|
| Klient → serwer, pierwszy komunikat | `hello` | `version: 1`, `token` to ostatnie 24 bajty kodu, w Base64 URL-safe bez dopełnienia |
| Serwer → klient | `ready` | `version: 1`. Opcjonalne `chords: true` oznacza obsługę `chord`. |
| Serwer → klient | `error` | `reason` to `auth`, `busy`, `protocol` lub `input`. Kończy sesję. |
| Klient → serwer | `move` | `x` i `y`, względne liczby całkowite od −127 do 127 |
| Klient → serwer | `scroll` | `y`, liczba skoków od −10 do 10. Dodatnia przewija w górę. |
| Klient → serwer | `button` | `button` to `left` lub `right`. `action` to `down`, `up` lub `tap`. |
| Klient → serwer | `key` | `key` to `a`–`z`, `escape`, `tab`, `enter`, `backspace`, `delete`, `space`, `left`, `right`, `up`, `down`. Opcjonalne `mods` zawiera `ctrl`, `alt` lub `shift`. |
| Klient → serwer | `chord` | `keys` to niepusta tablica różnych nazw klawiszy z listy poniżej. Klient wysyła ją po otrzymaniu `chords: true`. |
| Klient → serwer | `text` | `text` zawiera od 1 do 64 znaków ze zbioru opisanego w specyfikacji MVP |
| Klient → serwer | `ping` | Brak dodatkowych pól |
| Serwer → klient | `pong` | Brak dodatkowych pól |

Po `ready` klient co 3 sekundy wysyła `ping`. Każda strona zamyka połączenie po 12 sekundach bez odbioru. Serwer zwalnia przytrzymane przyciski przed przyjęciem nowej sesji. Zdarzenie `key` naciska i zwalnia klawisz oraz modyfikatory w ramach jednego komunikatu.

## Kombinacje klawiszy

`chord` przyjmuje nazwy z komunikatu `key` oraz następujące klawisze.

- Cyfry `0`–`9`, klawisze funkcyjne `f1`–`f12`.
- Klawisze interpunkcyjne `grave`, `minus`, `equal`, `leftbracket`, `rightbracket`, `backslash`, `semicolon`, `apostrophe`, `comma`, `period`, `slash`.
- Modyfikatory `ctrl`, `shift`, `alt`, `meta`, `rightctrl`, `rightshift`, `altgr`, `rightmeta`.
- Pozostałe klawisze `capslock`, `insert`, `home`, `end`, `pageup`, `pagedown`, `printscreen`, `scrolllock`, `pause`, `menu`.

Serwer sprawdza całą tablicę przed wysłaniem zdarzeń do urządzenia wejścia. Pusta tablica, powtórzenie lub nieznana nazwa powodują błąd `protocol`. Serwer naciska najpierw modyfikatory, potem pozostałe wybrane klawisze w kolejności z tablicy. Wszystkie naciśnięcia trafiają do jednej ramki wejścia. Następna ramka zwalnia wszystkie klawisze w odwrotnej kolejności. Komunikaty `key` i `text` zachowują dotychczasowe formaty.

## Tryby Keyboard w aplikacji Android

- **Live** otwiera klawiaturę systemową po wejściu w tryb przy aktywnym połączeniu. Na Pi od razu pojawiają się obsługiwane znaki, także podczas składania słowa przez IME. Na telefonie widać tylko klawiaturę i przyciski sterowania. Po schowaniu klawiatury systemowej przycisk **Show keyboard** otwiera ją ponownie. Zmiany w końcówce wpisywanego tekstu są przekazywane za pomocą Backspace i dopisania zmienionej części. Obowiązuje zakres znaków z MVP. Dostępne pozostają przyciski klawiszy i przełączniki modyfikatorów znane z pierwszej wersji.
- **Shortcuts** wyświetla zapisane lokalnie kombinacje w kolejności ustalonej przez użytkownika. Można je uruchomić, usunąć, przesunąć o jedno miejsce do góry lub w dół oraz przejść do dodawania przez **Add shortcut**. Lista i kolejność są zachowywane po ponownym uruchomieniu aplikacji.
- **Manual** żąda orientacji poziomej i pokazuje pełny blok QWERTY z cyframi, interpunkcją, klawiszami funkcyjnymi, modyfikatorami, strzałkami i nawigacją. Po wyjściu z trybu aplikacja wraca do domyślnej orientacji systemowej. Gdy system zachowuje bieżącą orientację okna, klawiatura pozostaje dostępna w przewijanym widoku. Dotyczy to m.in. [dużych ekranów w Androidzie 17](https://developer.android.com/develop/adaptive-apps/guides/app-orientation-aspect-ratio-resizability). Stuknięcie przełącza zaznaczenie klawisza. **Send** wysyła zaznaczone klawisze w jednym `chord`. **Save** dopisuje kombinację na końcu listy skrótów, jeśli jeszcze jej tam nie ma. Obie akcje wymagają co najmniej jednego klawisza i zachowują zaznaczenie.
- Do wysyłania kombinacji potrzebne jest aktywne połączenie z serwerem obsługującym `chord`. W przeciwnym razie można przygotowywać i porządkować skróty. Zmiana trybu i obrót wywołany przez Manual nie zrywają połączenia.

### Kryteria odbioru

1. Połącz Androida z Pi, ustaw fokus w edytorze na Pi i wybierz **Keyboard → Live**. Klawiatura Androida otwiera się automatycznie. Wpisz `Zażółć gęślą jaźń! 123` i usuń znak. Sprawdź, że zmiany widać od razu na Pi, a na telefonie są widoczne klawiatura i przyciski sterowania. Schowaj klawiaturę gestem Wstecz, otwórz ją przyciskiem **Show keyboard** i sprawdź dalsze pisanie. Powtórz z IME składającym wyraz i sprawdź korektę końcówki oraz brak powielenia po zatwierdzeniu.
2. Przejdź do **Manual** na telefonie trzymanym pionowo. Sprawdź obrót, zaznacz Ctrl i A, naciśnij **Send** i sprawdź zaznaczenie całego tekstu w edytorze. Sprawdź też kombinację dwóch zwykłych klawiszy za pomocą podglądu zdarzeń wejścia na Pi. Oba zdarzenia naciśnięcia mają poprzedzać pierwsze zwolnienie.
3. Zapisz Ctrl+A przez **Save**. W **Shortcuts** dodaj inną kombinację przez **Add shortcut**, przesuń ją przed Ctrl+A i uruchom Ctrl+A z listy. Uruchom ponownie aplikację, sprawdź kolejność, usuń jeden skrót i sprawdź aktualną listę po kolejnym uruchomieniu.
4. Przełącz się z Manual na Shortcuts, a następnie z Manual na Touchpad. Sprawdź powrót domyślnej orientacji i możliwość dalszego sterowania bez ponownego łączenia. Z serwerem sprzed zmiany sprawdź Live oraz dostępność zapisu i porządkowania skrótów przy wyłączonej wysyłce kombinacji.
