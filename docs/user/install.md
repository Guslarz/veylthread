# Instalacja Veylthread

Potrzebujesz telefonu z Androidem 10 lub nowszym, Raspberry Pi OS Desktop oraz wspólnej sieci lokalnej. Android 17 poprosi o dostęp do urządzeń w pobliżu. Pi może być podłączone do routera kablem Ethernet. Sieć gościnna z izolacją klientów może blokować połączenie.

## Pobierz pliki

Otwórz **Releases** w repozytorium Veylthread. Z jednego wydania pobierz APK, właściwe archiwum serwera i `SHA256SUMS`. Na Pi polecenie `uname -m` zwróci zwykle `aarch64` dla ARM64 lub `armv7l` dla ARMv7. Na Raspberry Pi 5 z 64-bitowym Raspberry Pi OS wybierz ARM64. W katalogu z pobranymi plikami możesz je sprawdzić przez `sha256sum -c --ignore-missing SHA256SUMS`.

Te same pliki są w GitHub Packages. Z komputera z zainstalowanym ORAS pobierzesz je poleceniem `oras pull ghcr.io/OWNER/REPOSITORY:TAG`, podstawiając właściciela, nazwę repozytorium małymi literami i tag. Pakiet prywatny wymaga uwierzytelnienia.

## Raspberry Pi

W przykładzie zastąp `VERSION` numerem wydania bez `v` i w razie potrzeby wybierz `armv7`.

```sh
tar -xzf veylthread-server-VERSION-linux-arm64.tar.gz
cd veylthread-server-VERSION-linux-arm64
sudo ./install.sh
hostname -I
sudo veylthread-server pairing-code
```

Kod parowania daje dostęp do zdalnego wejścia. Przenieś go bezpośrednio na telefon i zachowaj prywatnie. Serwer nasłuchuje na porcie TCP 47717. Jeśli Pi ma zaporę, dopuść ten port z sieci lokalnej. Do wprowadzania tekstu w ustawieniach klawiatury pulpitu wybierz układ **Polish** z wariantem domyślnym.

## Android

1. Otwórz APK na telefonie. Jeżeli system poprosi, zezwól używanej aplikacji (np. Pliki) na instalowanie z tego źródła. Gdy instalator urządzenia ogranicza instalację z pliku, możesz użyć `adb install ścieżka/do/aplikacji.apk` po włączeniu debugowania USB.
2. W Veylthread wpisz adres Pi widoczny w wyniku `hostname -I` i wklej kod. Kliknij **Connect**. Zaakceptuj uprawnienie do sieci lokalnej, jeżeli system o nie zapyta.
3. Na ekranie **Touchpad** przesuń palcem, stuknij jednym lub dwoma palcami, przewijaj dwoma palcami, a do przeciągnięcia przytrzymaj palec przed przesunięciem.
4. Na ekranie **Keyboard** wybierz tryb.
   - **Live** otwiera klawiaturę Androida. Wpisywane znaki od razu trafiają do aktywnego pola na Pi. Po schowaniu klawiatury możesz ją przywołać przyciskiem **Show keyboard**.
   - **Manual** otwiera klawiaturę QWERTY w poziomie. Dotknij klawiszy, np. **Ctrl** i **A**, a potem naciśnij **Send**, aby nacisnąć je razem na Pi, lub **Save**, aby zapisać kombinację.
   - **Shortcuts** pokazuje zapisane skróty. Dotknij kombinacji, aby ją uruchomić. **Add shortcut** otwiera klawiaturę do wybrania klawiszy. Użyj **Move up**, **Move down** i **Remove**, aby uporządkować listę.
5. Po powrocie do aplikacji użyj **Connect**, aby wznowić sterowanie. Jeżeli zmienił się adres Pi, otwórz **Connection** i podaj nowy adres oraz kod.

## Aktualizacja i diagnostyka

Wysyłanie kombinacji z trybów **Manual** i **Shortcuts** wymaga aktualizacji serwera. Uruchom instalator z nowego archiwum serwera. Zachowa tożsamość w `/etc/veylthread/server.json`. Na telefonie otwórz nowy APK podpisany tym samym kluczem. Parowanie jest zapisywane lokalnie w aplikacji.

Jeżeli masz wcześniejszą wersję klienta z identyfikatorem `io.veylthread.android`, Android zainstaluje wersję `com.guslarz.veylthread` jako osobną aplikację. W nowej aplikacji wpisz adres Pi i wklej dotychczasowy kod parowania. To samo dotyczy wersji debugowania, których identyfikatory mają końcówkę `.debug`.

Jeżeli klient zgłasza brak połączenia, sprawdź adres, dostęp do sieci lokalnej w Androidzie i stan usługi na Pi.

```sh
systemctl status veylthread
journalctl -u veylthread -b --no-pager
ls -l /dev/uinput
```

Port lub adres nasłuchu możesz zmienić w `/etc/veylthread/listen.conf`. Wpis `VEYLTHREAD_LISTEN=192.168.1.25:47717` ograniczy nasłuch do wskazanego adresu. Wczytaj zmianę przez `sudo systemctl restart veylthread`. W razie wymiany kodu zatrzymaj usługę, przenieś `/etc/veylthread/server.json` do prywatnej kopii i ponownie uruchom instalator. Następnie sparuj telefon z nowym kodem.
