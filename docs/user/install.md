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
sudo apt install avahi-daemon
sudo ./install.sh
```

Uruchom instalator przez `sudo` z konta używanego na pulpicie Pi. Na tym koncie pojawią się powiadomienia z kodem. Przy instalacji z powłoki roota wskaż konto przez `VEYLTHREAD_DESKTOP_USER`. Zapora na Pi musi przepuszczać mDNS (UDP 5353) i połączenia z sieci lokalnej na port serwera (domyślnie TCP 47717). Do wprowadzania tekstu w ustawieniach klawiatury pulpitu wybierz układ **Polish** z wariantem domyślnym.

## Android

1. Otwórz APK na telefonie. Jeżeli system poprosi, zezwól używanej aplikacji (np. Pliki) na instalowanie z tego źródła. Gdy instalator urządzenia ogranicza instalację z pliku, możesz użyć `adb install ścieżka/do/aplikacji.apk` po włączeniu debugowania USB.
2. Otwórz Veylthread i zaakceptuj dostęp do sieci lokalnej, jeżeli Android o niego zapyta. Wybierz serwer z listy. Na pulpicie Pi pojawi się powiadomienie z sześciocyfrowym kodem. Przepisz go w ciągu minuty i wybierz **Pair and connect**. Po wygaśnięciu użyj **Request code**. Każdego kodu można użyć do jednego parowania.
3. Na ekranie **Touchpad** przesuń palcem, stuknij jednym lub dwoma palcami, przewijaj dwoma palcami, a do przeciągnięcia przytrzymaj palec przed przesunięciem.
4. Na ekranie **Keyboard** wybierz tryb.
   - **Live** otwiera klawiaturę Androida. Wpisywane znaki od razu trafiają do aktywnego pola na Pi. Po schowaniu klawiatury możesz ją przywołać przyciskiem **Show keyboard**.
   - **Manual** otwiera klawiaturę QWERTY w poziomie. Dotknij klawiszy, np. **Ctrl** i **A**, a potem naciśnij **Send**, aby nacisnąć je razem na Pi, lub **Save**, aby zapisać kombinację.
   - **Shortcuts** pokazuje zapisane skróty. Dotknij kombinacji, aby ją uruchomić. **Add shortcut** otwiera klawiaturę do wybrania klawiszy. Użyj **Move up**, **Move down** i **Remove**, aby uporządkować listę.
5. Po powrocie do aplikacji użyj **Connect** lub wybierz serwer oznaczony jako **Paired**. Aplikacja odnajduje aktualny adres serwera i łączy się bez kodu.

Na ekranie połączenia pasek postępu oznacza, że wyszukiwanie trwa. Użyj **Stop search**, aby je zatrzymać, lub **Find servers**, aby je ponowić. Możesz wybierać serwery z listy także w trakcie wyszukiwania.

Do ręcznego połączenia wybierz **Connect by address** i podaj adres serwera. Długi kod do tego trybu otrzymasz na Pi poleceniem `sudo veylthread-server pairing-code`. Przy uruchomieniu z własną konfiguracją przekaż tę samą ścieżkę w opcji `--config`.

## Aktualizacja i diagnostyka

Wysyłanie kombinacji z trybów **Manual** i **Shortcuts** wymaga aktualnego serwera. Uruchom instalator z nowego archiwum serwera. Zachowa tożsamość w `/etc/veylthread/server.json`. Na telefonie otwórz nowy APK podpisany tym samym kluczem. Parowania są zapisywane na Pi w `/var/lib/veylthread` i w aplikacji.

Android instaluje wersję `com.guslarz.veylthread` jako osobną aplikację obok wydania `io.veylthread.android`. W takim przypadku wybierz serwer i sparuj nową aplikację od nowa. To samo dotyczy wersji debugowania z końcówką `.debug`.

Jeśli lista serwerów jest pusta podczas wyszukiwania, sprawdź dostęp do sieci lokalnej w Androidzie oraz stan Avahi i Veylthread na Pi. Serwer nasłuchujący wyłącznie na `127.0.0.1` obsługuje połączenia lokalne, np. przez przekierowanie ADB. Automatyczne wykrywanie wymaga nasłuchu i ogłoszenia DNS-SD na wspólnej sieci. Jeśli kod się nie pojawia, zaloguj się na konto pulpitu użyte podczas instalacji i ponów żądanie w aplikacji. Sesja tego konta musi udostępniać usługę powiadomień `org.freedesktop.Notifications`. Na pulpicie Wayland z Labwc możesz użyć pakietu `mako-notifier`, jeśli w sesji brakuje działającej usługi powiadomień.

```sh
systemctl status avahi-daemon veylthread
journalctl -u veylthread -b --no-pager
ls -l /dev/uinput
```

Port lub adres nasłuchu możesz zmienić w `/etc/veylthread/listen.conf`. Wpis `VEYLTHREAD_LISTEN=192.168.1.25:47717` ograniczy nasłuch do wskazanego adresu. Wczytaj zmianę przez `sudo systemctl restart veylthread`. Aby unieważnić wszystkie parowania, zatrzymaj usługę, przenieś `/etc/veylthread/server.json` do prywatnej kopii i ponownie uruchom instalator. Następnie sparuj telefon z nową tożsamością serwera.
