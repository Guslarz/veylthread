# Protokół v1

[Zgłoszenie #6](https://github.com/Guslarz/veylthread/issues/6)

## Wykrywanie i parowanie

Serwer ogłasza w sieci lokalnej usługę DNS-SD `_veylthread._tcp.local.` z nazwą hosta, portem TCP (domyślnie 47717) i rekordem TXT `id` zawierającym SHA-256 certyfikatu DER w Base64 URL-safe bez dopełnienia. Android automatycznie wykrywa usługi na pierwszym planie, prezentuje listę serwerów i używa aktualnego adresu wybranej usługi. Zapisane parowanie jest związane z tożsamością serwera, więc zmiana adresu lub portu nie wymaga kodu.

Równolegle do DNS-SD aplikacja sprawdza adres i port ostatniego udanego połączenia. W przypadku starszego parowania z ręcznie zapisanym adresem IP bez portu używa portu 47717. Pokazuje serwer na liście po krótkim sprawdzeniu certyfikatu przez TLS. Podczas sprawdzania aplikacja nie wysyła tokenu ani żądania kodu. Wynik DNS-SD dla tej samej tożsamości zastępuje zapamiętany adres.

Po wykryciu nieznanej tożsamości aplikacja wysyła `pair_probe` przez TLS 1.3. Serwer przyjmuje żądania parowania od klientów na lokalnym łączu i wyświetla sześciocyfrowy kod w systemowym powiadomieniu pulpitu, o ile nie ma już aktywnego kodu. Każdy kod obowiązuje przez 60 sekund od wygenerowania, dopuszcza do pięciu rozpoczętych prób i pozwala zapisać maksymalnie jedno parowanie. Aplikacja umożliwia ponowienie żądania kodu. Przy braku sesji pulpitu lub błędzie powiadomienia serwer odsyła `notification`.

Aplikacja używa kodu jako hasła w [SPAKE2-edwards25519-SHA256-HKDF-HMAC](https://www.rfc-editor.org/rfc/rfc9382.html). Role A i B identyfikują odpowiednio ciągi UTF-8 `veylthread-client` i `veylthread-server`. Strony wyprowadzają skalar hasła jako `SHA512(kod ASCII) mod p`, interpretując skrót jako liczbę little-endian, gdzie `p` jest rzędem podgrupy Edwards25519. Dane AAD to 32 bajty skrótu certyfikatu faktycznie użytego w TLS. Aplikacja wysyła token dopiero po weryfikacji potwierdzenia serwera. Serwer zapisuje wyłącznie SHA-256 losowego, 24-bajtowego tokenu klienta. Aplikacja zapisuje token zaszyfrowany kluczem Android Keystore i sprawdza pin certyfikatu przy późniejszych połączeniach. Zapis tokenu na serwerze i zużycie kodu następują pod tą samą blokadą. Wymiana certyfikatu unieważnia parowania.

Serwer zachowuje obsługę tokenu v1 z konfiguracji na potrzeby starszych klientów. Zaktualizowana aplikacja przenosi własne istniejące parowanie, kiedy wykryje usługę z tym samym skrótem certyfikatu. Stary kod administracyjny ma 75 znaków Base64 URL-safe bez dopełnienia i zawiera skrót certyfikatu oraz 24-bajtowy token.

Komunikat to obiekt JSON w UTF-8 zakończony LF, maksymalnie 4096 bajtów razem z LF. Pola binarne używają Base64 URL-safe bez dopełnienia. Nazwy klawiszy są niezależne od platformy. Wartości są następujące.

| Kierunek | Typ | Pola |
|---|---|---|
| Klient → serwer, pierwszy komunikat | `pair_probe` | `version: 1` |
| Serwer → klient | `pair_pending` | `version: 1`, potwierdza dostępność kodu i kończy połączenie |
| Klient → serwer, pierwszy komunikat | `pair` | `version: 1`, `point` to punkt A w formacie skompresowanym Ed25519 |
| Serwer → klient | `pair_challenge` | `version: 1`, `point` to punkt B, `proof` to MAC strony B |
| Klient → serwer | `pair_confirm` | `version: 1`, `proof` to MAC strony A, `token` to 24 losowe bajty |
| Serwer → klient | `paired` | `version: 1`, potwierdza trwały zapis parowania |
| Klient → serwer, pierwszy komunikat lub po `paired` | `hello` | `version: 1`, `token` to poświadczenie klienta |
| Serwer → klient | `ready` | `version: 1`. Opcjonalne `chords: true` oznacza obsługę `chord`. |
| Serwer → klient | `error` | `reason` to `auth`, `busy`, `protocol`, `input`, `pair_expired`, `pair_attempts`, `notification` lub `pairing`. Kończy sesję. |
| Klient → serwer | `move` | `x` i `y`, względne liczby całkowite od −127 do 127 |
| Klient → serwer | `scroll` | `y`, liczba skoków od −10 do 10. Dodatnia przewija w górę. |
| Klient → serwer | `button` | `button` to `left` lub `right`. `action` to `down`, `up` lub `tap`. |
| Klient → serwer | `key` | `key` to `a`–`z`, `escape`, `tab`, `enter`, `backspace`, `delete`, `space`, `left`, `right`, `up`, `down`. Opcjonalne `mods` zawiera `ctrl`, `alt` lub `shift`. |
| Klient → serwer | `chord` | `keys` to niepusta tablica różnych nazw klawiszy z listy poniżej. Klient wysyła ją po otrzymaniu `chords: true`. |
| Klient → serwer | `text` | `text` zawiera od 1 do 64 znaków ze zbioru opisanego w specyfikacji MVP |
| Klient → serwer | `ping` | Brak dodatkowych pól |
| Serwer → klient | `pong` | Brak dodatkowych pól |

Po `ready` klient co 3 sekundy wysyła `ping`. Każda strona zamyka połączenie po 12 sekundach bez odbioru. Serwer zwalnia przytrzymane przyciski przed przyjęciem nowej sesji. Zdarzenie `key` naciska i zwalnia klawisz oraz modyfikatory w ramach jednego komunikatu.

## Stan wyszukiwania w aplikacji Android

[Zgłoszenie #11](https://github.com/Guslarz/veylthread/issues/11)

Ekran połączenia pokazuje uruchamianie, aktywne wyszukiwanie i zatrzymywanie wraz ze wskaźnikiem postępu. Po potwierdzeniu zatrzymania wskaźnik znika, a aplikacja pokazuje przycisk ponownego wyszukiwania. Błąd Androida lub brak uprawnienia ma odrębny komunikat. Użytkownik może zatrzymać wyszukiwanie i nadal wybrać znaleziony serwer. Aktywne wyszukiwanie dodaje wyniki bez blokowania listy. Po przejściu aplikacji w tło wyszukiwanie jest zatrzymywane. Po powrocie aplikacja uruchamia je ponownie, jeśli dostęp do sieci lokalnej jest dozwolony.

### Kryteria odbioru zgłoszenia #11

- Otwórz ekran połączenia w sieci bez serwera. Po uruchomieniu wyszukiwania nadal widać wskaźnik i opis stanu.
- Wybierz **Stop search**. Po potwierdzeniu przez system widać **Search stopped** i **Find servers**. Wybierz **Find servers** i zaczekaj na powrót wskaźnika. Wykryte serwery dają się wybrać podczas trwania wyszukiwania i po jego ręcznym zatrzymaniu.
- Cofnij dostęp do sieci lokalnej na Androidzie 17. Ekran informuje o braku uprawnienia i nie pokazuje aktywnego wyszukiwania.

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

## Kryteria odbioru zgłoszenia #6

- Na wspólnej sieci otwórz aplikację i wybierz Pi z listy bez wpisywania adresu ani portu. Wykrycie niesparowanego serwera wyświetla na pulpicie Pi powiadomienie z sześcioma cyframi, również gdy kod zaczyna się zerem.
- Spróbuj podać zły kod, poczekaj ponad minutę i spróbuj ponownie. Obie próby są odrzucane. Poproś o nowy kod i sparuj urządzenia. Drugi telefon nie może użyć raz wykorzystanego kodu.
- Uruchom ponownie aplikację i usługę, a następnie zmień w sieci adres lub port Pi. Wybierz serwer z listy i użyj touchpada bez wpisywania kodu. Telefon nie wysyła zapisanego tokenu do serwera z innym certyfikatem.
- Sprawdź równoczesne próby z tym samym kodem i potwierdzenia obliczone dla innego certyfikatu. Co najwyżej jedna próba zapisuje token. Potwierdzenia powiązane z innym certyfikatem kończą się błędem.
- Po udanym połączeniu uruchom ponownie aplikację z opóźnionymi odpowiedziami DNS-SD. Zapisany serwer jest dostępny po sprawdzeniu certyfikatu. Zmień jego port lub zastąp go serwerem z innym certyfikatem pod starym adresem. Stary adres nie daje wpisu na liście, a odpowiedź DNS-SD właściwego serwera pozwala połączyć się bez ponownego parowania.
