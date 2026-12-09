using System;
using System.IO;
using System.Security.Cryptography;
using System.Text;
using UnityEngine;

namespace SiegeLines.Core
{
    /// <summary>Everything the game remembers between launches. Bump <see cref="CurrentVersion"/> when fields change.</summary>
    [Serializable]
    public class SaveData
    {
        public const int CurrentVersion = 2;
        public int version = CurrentVersion;
        public long savedAtUnix;

        // settings
        public int difficulty = (int)Difficulty.Medium;
        public int sendIndex = 1;
        public bool showRange = true;
        public bool sound = true;
        public bool music = true;
        public bool vibration = true;
        public bool tutorialDone;
        public int battles;

        // campaign + daily
        public string stars = "";
        public int dailyLast;
        public int dailyStreak;
        public int dailyBest;

        // lifetime record
        public LifetimeStats stats = new LifetimeStats();

        /// <summary>A battle interrupted by the app closing (JSON of a MatchSnapshot), or empty.</summary>
        public string snapshot = "";

        // v2: economy, rewards, trophies, cosmetics
        public int coins;
        public int coinsEarnedTotal;
        public int dailyRewardLast;       // yyyymmdd of the last login reward claimed
        public int dailyRewardIndex;      // 0..6 position in the 7-day calendar
        public string trophies = "";      // one digit per achievement: 0 locked, 1 unlocked, 2 reward claimed
        public string ownedColors = "blue";
        public string ownedHelmets = "basic";
        public string color = "blue";
        public string helmet = "basic";
        public int qualityTier;           // chosen by the performance governor for this device
    }

    [Serializable]
    public class LifetimeStats
    {
        public int battles, wins, losses;
        public int troopsSent, buildingsTaken, enemiesDefeated, upgrades;
        public float secondsPlayed;
        public float fastestWin;
        // v2
        public int flawlessWins;          // won without losing a building
        public int quickWins;             // won in under a minute
        public int dailyWins;
    }

    /// <summary>The file on disk: the save as a JSON string plus its SHA-256, so damage is detected.</summary>
    [Serializable]
    class SaveEnvelope
    {
        public int format = 1;
        public string sha256;
        public string data;
    }

    /// <summary>
    /// Reads and writes the save file. Writes are atomic (temp file, then swap) and the previous
    /// good file is kept as a backup, so a crash or a full disk mid-write never loses progress.
    /// Each file carries a checksum; a damaged main file falls back to the backup, and a damaged
    /// backup falls back to defaults. The first launch after updating imports the old PlayerPrefs.
    /// </summary>
    public static class SaveSystem
    {
        public const string FileName = "siegelines.save";
        public const string BackupName = "siegelines.save.bak";
        const string TempName = "siegelines.save.tmp";

        static SaveData data;
        static string directory;
        static bool dirty;
        static float lastFlush;

        /// <summary>Why the last load used what it used (tests, diagnostics).</summary>
        public static string LastLoadSource { get; private set; } = "";
        public static int Writes { get; private set; }

        public static string Directory => directory ?? Application.persistentDataPath;
        public static string MainPath => Path.Combine(Directory, FileName);
        public static string BackupPath => Path.Combine(Directory, BackupName);

        public static SaveData Data
        {
            get
            {
                if (data == null) Load();
                return data;
            }
        }

        /// <summary>Points the save somewhere else (tests) and forgets the loaded copy.</summary>
        public static void UseDirectory(string dir)
        {
            directory = dir;
            data = null;
            dirty = false;
        }

        public static void MarkDirty() => dirty = true;
        public static bool IsDirty => dirty;

        /// <summary>Writes if something changed and at least <paramref name="minInterval"/> seconds passed.</summary>
        public static void FlushIfDue(float now, float minInterval = 0.75f)
        {
            if (dirty && now - lastFlush >= minInterval) { Flush(); lastFlush = now; }
        }

        // ───────────────────────────── load ─────────────────────────────

        public static void Load()
        {
            if (TryRead(MainPath, out data)) LastLoadSource = "main";
            else if (TryRead(BackupPath, out data))
            {
                LastLoadSource = "backup";
                Debug.LogWarning("[SiegeLines] Save file was damaged; restored the backup.");
                dirty = true;
            }
            else if (!File.Exists(MainPath) && !File.Exists(BackupPath) && HasLegacyPrefs())
            {
                data = FromLegacyPrefs();
                LastLoadSource = "migrated";
                dirty = true;
            }
            else
            {
                if (File.Exists(MainPath) || File.Exists(BackupPath))
                    Debug.LogWarning("[SiegeLines] Save files were unreadable; starting fresh.");
                data = new SaveData();
                LastLoadSource = "new";
            }
            Upgrade(data);
        }

        static bool TryRead(string path, out SaveData result)
        {
            result = null;
            try
            {
                if (!File.Exists(path)) return false;
                var env = JsonUtility.FromJson<SaveEnvelope>(File.ReadAllText(path, Encoding.UTF8));
                if (env == null || string.IsNullOrEmpty(env.data) || Hash(env.data) != env.sha256) return false;
                result = JsonUtility.FromJson<SaveData>(env.data);
                return result != null;
            }
            catch (Exception) { return false; }
        }

        /// <summary>Brings older saves up to the current layout.</summary>
        static void Upgrade(SaveData d)
        {
            if (d.stats == null) d.stats = new LifetimeStats();
            if (d.stars == null) d.stars = "";
            if (d.snapshot == null) d.snapshot = "";
            if (d.version < 2)
            {
                // v1 → v2: coins arrived. Players who already earned stars get coins for them (5 each).
                int stars = 0;
                foreach (var c in d.stars) if (c >= '1' && c <= '3') stars += c - '0';
                d.coins += stars * 5;
                d.coinsEarnedTotal += stars * 5;
                if (string.IsNullOrEmpty(d.ownedColors)) d.ownedColors = "blue";
                if (string.IsNullOrEmpty(d.ownedHelmets)) d.ownedHelmets = "basic";
                if (string.IsNullOrEmpty(d.color)) d.color = "blue";
                if (string.IsNullOrEmpty(d.helmet)) d.helmet = "basic";
                if (d.trophies == null) d.trophies = "";
            }
            if (d.version < SaveData.CurrentVersion) { d.version = SaveData.CurrentVersion; dirty = true; }
        }

        // ───────────────────────────── write ─────────────────────────────

        public static void Flush()
        {
            if (data == null) return;
            try
            {
                System.IO.Directory.CreateDirectory(Directory);
                data.savedAtUnix = DateTimeOffset.UtcNow.ToUnixTimeSeconds();
                string json = JsonUtility.ToJson(data);
                var env = new SaveEnvelope { data = json, sha256 = Hash(json) };
                string tmp = Path.Combine(Directory, TempName);
                File.WriteAllText(tmp, JsonUtility.ToJson(env), Encoding.UTF8);
                // keep the last good file as the backup, then swap the new one in
                if (File.Exists(MainPath))
                {
                    if (File.Exists(BackupPath)) File.Delete(BackupPath);
                    File.Move(MainPath, BackupPath);
                }
                File.Move(tmp, MainPath);
                dirty = false;
                Writes++;
            }
            catch (Exception e)
            {
                Debug.LogWarning("[SiegeLines] Could not write the save file: " + e.Message);
            }
        }

        /// <summary>Wipes everything back to a fresh install (Settings → Reset everything).</summary>
        public static void ResetAll()
        {
            data = new SaveData();
            dirty = true;
            Flush();
        }

        public static string Hash(string s)
        {
            using (var sha = SHA256.Create())
            {
                var bytes = sha.ComputeHash(Encoding.UTF8.GetBytes(s));
                var sb = new StringBuilder(bytes.Length * 2);
                foreach (var b in bytes) sb.Append(b.ToString("x2"));
                return sb.ToString();
            }
        }

        // ───────────────────────────── migration from PlayerPrefs (Phases 4–6) ─────────────────────────────

        static readonly string[] LegacyKeys =
        {
            "sl.difficulty", "sl.sendIndex", "sl.showRange", "sl.tutorialDone", "sl.battles", "sl.sound", "sl.music",
            "sl.vibration", "sl.stars", "sl.dailyLast", "sl.dailyStreak", "sl.dailyBest",
        };

        static bool HasLegacyPrefs()
        {
            foreach (var k in LegacyKeys) if (PlayerPrefs.HasKey(k)) return true;
            return false;
        }

        static SaveData FromLegacyPrefs()
        {
            var d = new SaveData
            {
                difficulty = PlayerPrefs.GetInt("sl.difficulty", (int)Difficulty.Medium),
                sendIndex = PlayerPrefs.GetInt("sl.sendIndex", 1),
                showRange = PlayerPrefs.GetInt("sl.showRange", 1) == 1,
                tutorialDone = PlayerPrefs.GetInt("sl.tutorialDone", 0) == 1,
                battles = PlayerPrefs.GetInt("sl.battles", 0),
                sound = PlayerPrefs.GetInt("sl.sound", 1) == 1,
                music = PlayerPrefs.GetInt("sl.music", 1) == 1,
                vibration = PlayerPrefs.GetInt("sl.vibration", 1) == 1,
                stars = PlayerPrefs.GetString("sl.stars", ""),
                dailyLast = PlayerPrefs.GetInt("sl.dailyLast", 0),
                dailyStreak = PlayerPrefs.GetInt("sl.dailyStreak", 0),
                dailyBest = PlayerPrefs.GetInt("sl.dailyBest", 0),
            };
            // the save file is the only store from now on
            foreach (var k in LegacyKeys) PlayerPrefs.DeleteKey(k);
            PlayerPrefs.Save();
            return d;
        }

        /// <summary>Test hook: writes a save file in an older layout, as an earlier build would have.</summary>
        public static void WriteRawForTests(string saveJson)
        {
            System.IO.Directory.CreateDirectory(Directory);
            var env = new SaveEnvelope { data = saveJson, sha256 = Hash(saveJson) };
            File.WriteAllText(MainPath, JsonUtility.ToJson(env), Encoding.UTF8);
            data = null;
        }

        /// <summary>Test hook: writes legacy keys as Phases 4–6 did.</summary>
        public static void WriteLegacyPrefsForTests(int difficulty, string stars, bool tutorialDone)
        {
            PlayerPrefs.SetInt("sl.difficulty", difficulty);
            PlayerPrefs.SetString("sl.stars", stars);
            PlayerPrefs.SetInt("sl.tutorialDone", tutorialDone ? 1 : 0);
            PlayerPrefs.Save();
        }
    }

    /// <summary>Flushes the save shortly after changes and always when the app goes to the background or quits.</summary>
    public class SaveRunner : MonoBehaviour
    {
        /// <summary>Called right before the save is written on pause/quit (lets the battle snapshot itself).</summary>
        public static event Action Suspending;

        void Update() => SaveSystem.FlushIfDue(Time.unscaledTime);

        void OnApplicationPause(bool paused) { if (paused) Suspend(); }
        void OnApplicationFocus(bool focused) { if (!focused) Suspend(); }
        void OnApplicationQuit() => Suspend();

        public static void Suspend()
        {
            Suspending?.Invoke();
            SaveSystem.Flush();
        }
    }
}
