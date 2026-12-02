# Schedule / Supabase

Use the existing group Supabase project. Its schema was checked: `public.friend_requests` contains sender_id, receiver_id and status; `public.profiles` contains id and username; `public.list_friends()` returns accepted friends. The final SQL is `supabase/01_schedule.sql`. It was run successfully in the group's database; do not rerun just to use the app. For a compatible new environment an administrator may run this migration.

Run from the root pom.xml directory using Java 25 and Maven. Run `mvn clean javafx:run`. The supplied build already includes the public client key. Never commit private keys or tokens.

Schedule stores courses per authenticated user, calculates weekly next class and availability in Istanbul time, and refreshes automatically. Friends see only the schedule-derived availability and next-class countdown of accepted friends, not names or locations of classes. No schedule is shown as not shared. Token expiry requires logging in again.

Test two accounts: save/delete courses and reopen; ensure B cannot see A's courses, accepted friends see only the summary and non-friends do not see it.

## December navigation and reliability fixes

The current shared project already includes its Supabase publishable key in `AuthService.java`; a separate environment variable is not required for this build. Never add a secret key, service_role key, database password or session token to the repository. The course SQL migration is unchanged: existing deployments do not need to run it again. Live database permissions and existing Edge Functions must still be verified separately.

Use `mvn clean javafx:run` from the directory containing the root `pom.xml` (Java 25). The VS Code launch configuration no longer points at another student's JavaFX SDK; the Maven command is the recommended launcher.

All five sidebar destinations use `PageController`, including the Add Friend screen. Active page buttons are intentionally inert. Navigation keeps the same Scene and signed-in session. Friends refresh reloads incoming requests as well as accepted friends. Favorites and default location are now local to the signed-in account UUID in `~/.bilkent-pathfinder/`, rather than shared across accounts or stored inside the repository. Old local favorites/default location files are not automatically migrated; retain a backup and re-add your own preferences. Course data is still stored in Supabase.

Manual regression test (run before merging):
- Open Schedule, Favorite places, Profile, and Add Friend; from each open Friends directly. From Friends open Favorite places and Schedule directly. Repeat navigation and confirm the active button and logout stay correct.
- Add a course and route to it; reopen Schedule, check the start/end times, countdown, save/delete and refresh.
- Sign in to two accounts; send/accept/remove a friend request and use Refresh on Friends. Confirm schedule privacy and status. Sign out and sign in as the other account; local favorites/default location must not carry across.
- Save and remove favorites and default location; reopen the app and verify local persistence.
- Password recovery remains unimplemented (existing placeholder); token expiry still requires a new login.

Local static test: `python tests/verify_navigation.py`. The schedule and local-storage tests can be compiled with javac using the model/service classes in `src/main/java`. The full JavaFX application and live Supabase flows need a Java 25/Maven environment and the real project database.


## Navigasyon: eksik yol bağlantıları (son düzeltme)

Yerel `bilkent_map_data.json` dosyasında bazı yürüyüş ağları birbirinden kopuktur.
- Mapped yol kenarları önceliklidir. Dijkstra önce doğrulanmamış yol boşluklarının sayısını, sonra mesafeyi en aza indirir.
- Sadece farklı ağlardaki uygun uç düğümler arasında en fazla 15 m uzunluğunda tahmini bağlantı önerilir. Bilinen bina poligonlarından geçen veya köprü/tünel/kat farkı işaretli uçlar arasındaki bağlantılar önerilmez. Açıkça yaya erişimine kapalı yollar yüklenmez.
- Haritadaki mavi düz çizgi kayıtlı yol ağını, turuncu kesik çizgi tahmini bağlantıları (bina/konum erişimi dahil) gösterir. **UNVERIFIED ROUTE** gerçek bir yürüyüş bağlantısının doğrulanmadığı anlamına gelir; yerinde kontrol etmeden bu çizgiyi izlemeyin. Uzun boşluklarda `No path` korunur. Konum ile en yakın kayıtlı yol arasındaki tahmini erişim en fazla 80 m'dir.
- Harita verisi değiştirilmedi; tüm yolların fiziksel erişilebilirliği garanti edilmez. Kesin düzeltme için eksik yaya bağlantılarının yerinde doğrulanarak OpenStreetMap verisine eklenmesi gerekir.
- Supabase, Schedule ve Friends kodları bu son düzeltmede değişmedi.

Windows PowerShell'de proje kökünden rota testini çalıştırmak için (Maven bağımlılıkları indirilmiş olmalı):

```powershell
mvn compile
$jsonJar = "$env:USERPROFILE\.m2\repository\org\json\json\20240303\json-20240303.jar"
javac -cp "target/classes;$jsonJar" -d target/test-classes tests/CampusGraphRouteTest.java
java -cp "target/classes;target/test-classes;$jsonJar" CampusGraphRouteTest
```

Varsayılan Maven yerel depo yolu varsayılmıştır. Bu test, gerçek paketlenmiş harita verisindeki iki Bilkent Üniversitesi Giriş noktasından Mescit'e rota oluşmasını ve sentetik ağlarda kısa/uzun boşlukları, yol önceliğini kontrol eder.

### Merkez Kampüs Kütüphanesi düzeltmesi
Kütüphane A/B noktaları kopuk üst geçit yerine uygun zemin seviyesi yol düğümüne bağlanır. Son erişim bölümü tahminidir; fiziksel girişler doğrulanmamıştır. Find Nearest → Library iki Bilkent girişinden ve Mescit noktasından test edilmiştir.
