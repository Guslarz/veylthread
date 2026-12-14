# Protokół v1

TCP na porcie 47717 z TLS 1.3. Kod parowania to 75 znaków Base64 URL-safe bez dopełnienia. Dekoduje się do 32 bajtów SHA-256 certyfikatu DER i 24 losowych bajtów sekretu. Klient sprawdza certyfikat w trakcie handshake i dopiero potem wysyła sekret. Regeneracja konfiguracji Pi unieważnia kod i zapisane parowania.

Komunikat to obiekt JSON w UTF-8 zakończony LF, maksymalnie 4096 bajtów razem z LF. Nazwy klawiszy są niezależne od platformy. Wartości są następujące.

| Kierunek | Typ | Pola |
|---|---|---|
| Klient → serwer, pierwszy komunikat | `hello` | `version: 1`, `token` to ostatnie 24 bajty kodu, w Base64 URL-safe bez dopełnienia |
| Serwer → klient | `ready` | `version: 1` |
| Serwer → klient | `error` | `reason` to `auth`, `busy`, `protocol` lub `input`. Kończy sesję. |
| Klient → serwer | `move` | `x` i `y`, względne liczby całkowite od −127 do 127 |
| Klient → serwer | `scroll` | `y`, liczba skoków od −10 do 10. Dodatnia przewija w górę. |
| Klient → serwer | `button` | `button` to `left` lub `right`. `action` to `down`, `up` lub `tap`. |
| Klient → serwer | `key` | `key` to `a`–`z`, `escape`, `tab`, `enter`, `backspace`, `delete`, `space`, `left`, `right`, `up`, `down`. Opcjonalne `mods` zawiera `ctrl`, `alt` lub `shift`. |
| Klient → serwer | `text` | `text` zawiera od 1 do 64 znaków ze zbioru opisanego w specyfikacji MVP |
| Klient → serwer | `ping` | Brak dodatkowych pól |
| Serwer → klient | `pong` | Brak dodatkowych pól |

Po `ready` klient co 3 sekundy wysyła `ping`. Każda strona zamyka połączenie po 12 sekundach bez odbioru. Serwer zwalnia przytrzymane przyciski przed przyjęciem nowej sesji. Zdarzenie `key` naciska i zwalnia klawisz oraz modyfikatory w ramach jednego komunikatu.
