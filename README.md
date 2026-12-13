<div align="center">

<img src=".github/images/novar_logo.png" alt="NovarLauncher" width="160" />

# NovarLauncher

**Android için Minecraft: Java Edition başlatıcısı**

[![Lisans: GPL v3](https://img.shields.io/badge/Lisans-GPL--v3-blue.svg)](LICENSE)
![Platform](https://img.shields.io/badge/Platform-Android%208.0%2B-3DDC84)
![Dil](https://img.shields.io/badge/Kotlin%20%2B%20Java-7F52FF)

</div>

---

## Nedir?

NovarLauncher, Minecraft: Java Edition'ı Android telefon ve tabletlerde oynatan bir başlatıcıdır.
Sürüm indirme, mod yükleme, hesap girişi ve ekran kontrolleri tek uygulamada toplanmıştır.

## Özellikler

- **Sürüm yönetimi:** Vanilla, Fabric, Forge, NeoForge, Quilt ve OptiFine kurulumu
- **Mod ve paket indirme:** Modlar, kaynak paketleri ve modpack'ler doğrudan uygulamadan
- **Hesaplar:** Microsoft, çevrimdışı ve harici kimlik doğrulama
- **Dokunmatik kontroller:** Özelleştirilebilir düğmeler, hotbar kaydırma, jest desteği, gamepad ve fare desteği
- **Otomatik FPS Boost:** Mali GPU'lu telefonlarda (Mali-G57, G52, G76, G68 vb.) oyun açılırken otomatik uygulanır, ayar gerektirmez
- **Birden fazla oyun sürümü ve Java:** Her sürüm için ayrı Java, bellek ve render ayarı

## FPS Boost

Mali GPU algılanırsa oyun başlarken şunlar uygulanır:

| İşlem | Ayrıntı |
|-------|---------|
| Çözünürlük sınırı | Oyun çözünürlüğü en fazla %75 |
| Görsel ayarlar | `options.txt` içindeki render mesafesi, partikül, bulut, gölge gibi ağır ayarlar **yalnızca düşürülür**, hiçbir zaman yükseltilmez |
| Diğer GPU'lar | Hiçbir şey değişmez |

## Kurulum

1. [Releases](https://github.com/DarkXofiz/NovarLauncher/releases/latest) sayfasından telefonunun mimarisine uygun APK'yı indir.
2. APK'yı yükle (bilinmeyen kaynaklara izin vermen gerekebilir).
3. Uygulamayı aç, depolama iznini ver, hesabını ekle ve bir sürüm kur.

## Derleme

Gereksinimler: JDK 17, Android SDK, Android Studio veya Gradle.

```bash
git clone https://github.com/DarkXofiz/NovarLauncher.git
cd NovarLauncher
./gradlew :FCL:assembleDebug
```

Çıktı APK'ları `FCL/build/outputs/apk/` altında `NovarLauncher-<tür>-<sürüm>-<mimari>.apk` adıyla oluşur.

## Proje yapısı

| Klasör | Açıklama |
|--------|----------|
| `FCL/` | Ana uygulama (arayüz, oyun başlatma, kontroller) |
| `LWJGL/` | LWJGL 3.3.3 ve 3.4.1 modülleri |
| `Terracotta/` | Çok oyunculu bağlantı modülü |
| `ZipFileSystem/` | Zip dosya sistemi desteği |

## Bağlantılar

- GitHub: <https://github.com/DarkXofiz/NovarLauncher>
- Hata bildirimi: [Issues](https://github.com/DarkXofiz/NovarLauncher/issues)

## Lisans ve kaynak

NovarLauncher, [Fold Craft Launcher](https://github.com/FCL-Team/FoldCraftLauncher) (FCL-Team) tabanlı bir türevdir ve **GNU GPL v3** ile lisanslıdır; ayrıntılar için [LICENSE](LICENSE) dosyasına bak.
Kodun büyük bölümü HMCLCore'dan uyarlanmıştır, PojavLauncher ve Boat projelerinden parçalar içerir.
Dağıtım yaparken GPL v3 koşullarına uyman ve kaynak kodunu açık tutman gerekir.

Minecraft, Mojang Studios'un tescilli markasıdır. Bu proje Mojang veya Microsoft ile bağlantılı değildir.
