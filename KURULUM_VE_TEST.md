# Schedule / Supabase

Use the existing group Supabase project. Its schema was checked: `public.friend_requests` contains sender_id, receiver_id and status; `public.profiles` contains id and username; `public.list_friends()` returns accepted friends. The final SQL is `supabase/01_schedule.sql`. It was run successfully in the group's database; do not rerun just to use the app. For a compatible new environment an administrator may run this migration.

Run from the root pom.xml directory using Java 25 and Maven. In PowerShell set `$env:SUPABASE_PUBLISHABLE_KEY = "YOUR_PUBLISHABLE_KEY"` then run `mvn clean javafx:run`. Never commit keys or tokens.

Schedule stores courses per authenticated user, calculates weekly next class and availability in Istanbul time, and refreshes automatically. Friends see only the schedule-derived availability and next-class countdown of accepted friends, not names or locations of classes. No schedule is shown as not shared. Token expiry requires logging in again.

Test two accounts: save/delete courses and reopen; ensure B cannot see A's courses, accepted friends see only the summary and non-friends do not see it.
