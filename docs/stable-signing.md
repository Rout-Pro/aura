# Stable signing — ek hi signature har build mein

## Problem kya tha

Bina release keystore ke har GitHub Actions build **debug signing** se sign
hota tha, aur har runner ek **naya debug keystore** banata hai. Matlab har
build ki signature alag → naya APK purane ke upar install nahi hota →
uninstall karna padta tha → encrypted API-key store (Gemini key samet)
ud jata tha → har update par key dobara daalni padti thi.

## Hal

Workflow (`.github/workflows/build-apk.yml`) ab chaar repository secrets
dekhta hai. Chaaron maujood hon to har build **ek hi release key** se sign
hota hai aur purane build ke upar bina uninstall install ho jata hai —
keys/settings bache rehte hain. Koi secret na ho to build purane debug
signing se chalta rehta hai (build tootta nahi). Aadhe secrets hon to
build jaan-boojh kar fail hota hai, taaki galti se one-off signature
ship na ho jaye.

Keystore file **kabhi repo mein mat rakho** — repo public hai, jo bhi
keystore paayega wo is app ke naam par APK sign kar sakega. Keystore sirf
GitHub Actions secrets mein rehta hai.

## Ek baar ka setup (repo owner khud karega)

### 1. Keystore banao (apne computer par, repo ke bahar)

JDK ke `keytool` se. Password khud chuno — lamba, sirf letters+digits
(backslash/space mat rakho, properties file mein dikkat hoti hai).
Wahi password dono jagah (keystore + key) rakh sakte ho, aasan rahega.

```bash
keytool -genkeypair -v \
  -keystore aura-release.jks \
  -alias aura \
  -keyalg RSA -keysize 2048 \
  -validity 10000
```

Ye naam/organization poochega — kuch bhi bhar do, ye sirf certificate
mein dikhta hai. `aura-release.jks` file ko **surakshit jagah backup**
rakho (password ke saath): ye kho gayi to phir kabhi usi signature se
build nahi banega aur ek baar phir uninstall karna padega.

### 2. Keystore ko base64 mein badlo

```bash
# Linux / macOS:
base64 -w0 aura-release.jks > keystore-base64.txt
# Windows PowerShell:
[Convert]::ToBase64String([IO.File]::ReadAllBytes("aura-release.jks")) | Set-Content keystore-base64.txt
```

### 3. GitHub par chaar secrets daalo

Repo → **Settings → Secrets and variables → Actions → New repository
secret**, ek-ek karke:

| Secret naam         | Value                                      |
|---------------------|--------------------------------------------|
| `KEYSTORE_BASE64`   | `keystore-base64.txt` ka poora content     |
| `KEYSTORE_PASSWORD` | keystore ka password                       |
| `KEY_ALIAS`         | `aura` (jo alias upar diya tha)            |
| `KEY_PASSWORD`      | key ka password                            |

Secrets chat mein kabhi mat bhejo — seedha GitHub ki is screen par daalo.

### 4. Build chalao aur verify karo

Actions → **Build Aura APK** → Run workflow. Log mein:

- `Release signing configured from secrets (stable signature).` aana chahiye.
- `Verify APK signature` step certificate ka SHA-256 fingerprint print
  karta hai — **har build mein wahi fingerprint** matlab stable signing
  kaam kar rahi hai.

### Pehli baar ka note

Jo build abhi phone par hai wo debug-signed hai, isliye **pehla**
release-signed build ek aakhri baar uninstall maangega. Usse pehle app
mein **Settings → Backup & Restore → Export backup** karke passphrase
wala file bacha lo; naye install mein **Import backup** karte hi saari
keys wapas aa jayengi. Uske baad har update bina uninstall, bina key
dobara daale lagega.
