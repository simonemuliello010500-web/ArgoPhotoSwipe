# ArgoPhotoSwipe

Scorri le foto e i video del telefono: **destra = tieni, sinistra = elimina**.
Tutto avviene sul dispositivo. L'app **non ha il permesso INTERNET** (la build su GitHub fallisce se compare).

## Come funziona
- Le foto segnate "elimina" non vengono cancellate subito: finiscono in una lista da rivedere.
- Da "Rivedi ed elimina" scegli: **cestino** (recuperabile 30 giorni) oppure **definitivo**. Android chiede sempre la conferma di sistema.
- I progressi vengono salvati: puoi chiudere l'app e riprendere.
- Tocca un video per riprodurlo/pausarlo.

## Installazione
1. Ogni push su `main` compila l'APK (scheda **Actions**) e lo pubblica in **Releases → ultima versione → ArgoPhotoSwipe.apk**.
2. Scarica l'APK dal telefono e installalo (Android chiede di consentire l'installazione da browser/File).
3. Gli aggiornamenti si installano sopra la versione precedente (firma fissa).

## Grafica
Colori in `app/src/main/java/com/argo/photoswipe/ArgoTheme.kt`.
