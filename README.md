# Buzunar

Aplicație Android pentru evidența banilor personali. Înregistrezi o cheltuială în câteva secunde, urmărești bugetul săptămânal și vezi cât mai ai disponibil până la salariu. Datele rămân pe telefon până când alegi să le sincronizezi.

**[Descarcă ultima versiune](https://github.com/Aurasj/buzunar/releases/latest)** · [Toate versiunile](https://github.com/Aurasj/buzunar/releases) · Android 8.0+ · Română / English · RON / EUR

## Instalare și primii pași

1. Deschide ultima versiune de pe telefon, autentificat în GitHub cu un cont care are acces la proiect. Din **Assets** descarcă fișierul cu extensia `.apk`.
2. Deschide APK-ul. Dacă Android cere permisiunea de instalare, acord-o aplicației din care ai deschis fișierul. O poți retrage după instalare.
3. Alege limba și moneda, apoi introdu soldul de pornire. Pentru o actualizare, instalează APK-ul peste versiunea existentă, fără dezinstalare.
4. În **Setări → Buget și salariu**, alege limita săptămânală și ziua salariului. Ambele câmpuri sunt opționale. Înregistrează salariul separat când îl primești.

Aplicația funcționează offline, fără cont Google sau conexiune bancară. Sumele sunt stocate în bani (1/100 RON). Pentru EUR introduci manual cursul. Modificarea lui schimbă echivalentul afișat. Tranzacțiile existente se editează în lei.

## Utilizare

| Ecran | Ce poți face |
| --- | --- |
| Acasă | Adaugi o tranzacție cu **+**, folosești favoritele și apeși bara bugetului pentru detalii. |
| Istoric | Cauți cu sau fără diacritice, restrângi zile și filtrezi după calendar. |
| Statistici | Compari lunile, urmărești categoriile și consulți raportul lunar. |
| Setări | Gestionezi împrumuturi, recurențe, categorii, notificări, biometrie și copii de siguranță. |

**Bugetul** urmărește cheltuielile de luni până duminică. Roșul indică depășirea limitei orientative. Pentru estimarea până la salariu, Buzunar rezervă plățile recurente și datoriile cu scadență înainte de salariu. „Mai ai azi” ține cont de cheltuielile zilei. Media zilnică se recalculează după fiecare tranzacție.

**Împrumuturile** se sting prin rambursări pe înregistrarea inițială. „Am împrumutat” înseamnă că ai bani de recuperat, iar „Am luat împrumut” că ai bani de restituit.

**Favoritele** se salvează cu steluța din formular. O atingere pe Acasă înregistrează tranzacția. Poți anula rapid o adăugare din favorite sau o ștergere. Posibilele dubluri din importuri și recurențe rămân în așteptare până le verifici.

## Confidențialitate și recuperare

- Ochiul cere autentificare biometrică pentru totalurile ascunse. Blocarea întregii aplicații se activează separat. Tranzacțiile individuale, unele detalii din rapoarte și cheltuielile de pe widgeturi pot rămâne vizibile.
- Widgeturile 2×2 și 4×2 afișează cheltuielile de azi, numărul de tranzacții și comparația cu media zilelor anterioare din lună. Cel mare include și ultimele șapte zile.
- Rezumatul săptămânal poate fi activat din notificări. Este programat duminică în jurul orei 20, fără sume. Android poate întârzia livrarea.
- În **Setări → Copie și restaurare**, exportă un fișier criptat `.buzunar` în afara aplicației. Păstrează parola separat. Verifică fișierul în previzualizare înainte de o resetare. Limita la import este 16 MiB.
- Copia zilnică necesită acces persistent la citire și scriere. Copia locală de recuperare se pierde la dezinstalare sau ștergerea datelor. Restaurarea înlocuiește datele locale și oprește sincronizarea și copiile zilnice până la reactivare.

## Google Sheets și asistenți AI

Din Setări conectezi opțional Google Sheets. Aplicația creează un document **Buzunar** pentru un singur telefon. Soldurile, tranzacțiile, notițele și estimările devin accesibile serviciilor cu permisiune de citire. Trage în jos pe Acasă înainte să întrebi un asistent despre buget.

Telefonul validează intrările noi din `Inbox` și actualizează `Summary`, `Ledger` și `Processed`. Nu modifica manual aceste trei foi. Sincronizarea nu înlocuiește copia de siguranță. La configurarea de la zero se creează un document nou. [Ghid pentru asistenți și dezvoltatori](AGENTS.md)

## Dezvoltare pe Windows

Ai nevoie de Git, JDK 21, Android SDK Platform 35, Build Tools 34.0.0 și Platform Tools. Configurează `JAVA_HOME` și `ANDROID_HOME`. Wrapperul Gradle 8.9 este inclus.

```powershell
git clone https://github.com/Aurasj/buzunar.git
Set-Location buzunar
.\gradlew.bat :app:testReleaseUnitTest :app:assembleRelease
```

Comanda de mai sus și fluxul manual GitHub Actions generează un APK nesemnat. Pentru o instalare pe telefon, folosește un APK semnat din Releases. Pe PC-ul cu cheia originală configurată în `%LOCALAPPDATA%\Buzunar\Signing` poți rula una dintre comenzile următoare.

```powershell
.\deploy.ps1 -BuildOnly   # testează și semnează
.\deploy.ps1              # testează, semnează și instalează prin USB
```

Fișierul semnat se găsește în `app/build/usb/outputs/apk/release/Buzunar.apk`. Pentru Google Sheets, activează Sheets API și configurează un client OAuth Android pentru `ro.buzunar` și SHA-1 al certificatului folosit. Dacă proiectul este în testare, adaugă contul la utilizatorii de test. Permisiunea cerută este `drive.file`.
