using System;
using UnityEngine;

namespace SiegeLines.Core
{
    /// <summary>
    /// Campaign and daily-challenge progress: stars per level (0..3, best kept), unlocking, the
    /// daily streak, and the lifetime record. Stored in the save file (<see cref="SaveSystem"/>).
    /// </summary>
    public static class Progress
    {
        public static event Action Changed;

        static SaveData D => SaveSystem.Data;

        static int Digit(int level)
        {
            var s = D.stars;
            int i = level - 1;
            if (s == null || i < 0 || i >= s.Length) return 0;
            char c = s[i];
            return c >= '0' && c <= '3' ? c - '0' : 0;
        }

        static void SetDigit(int level, int value)
        {
            var chars = (D.stars ?? "").PadRight(GameConfig.CampaignLevelCount, '0').ToCharArray();
            chars[level - 1] = (char)('0' + Mathf.Clamp(value, 0, 3));
            D.stars = new string(chars);
        }

        public static int StarsFor(int level) => level < 1 || level > GameConfig.CampaignLevelCount ? 0 : Digit(level);

        public static int TotalStars
        {
            get { int t = 0; for (int i = 1; i <= GameConfig.CampaignLevelCount; i++) t += Digit(i); return t; }
        }

        /// <summary>Levels unlock one after another: the next one opens when the previous is beaten.</summary>
        public static int HighestUnlocked
        {
            get
            {
                for (int i = 1; i <= GameConfig.CampaignLevelCount; i++) if (Digit(i) == 0) return i;
                return GameConfig.CampaignLevelCount;
            }
        }

        public static bool IsUnlocked(int level) => level >= 1 && level <= HighestUnlocked;
        public static int NextLevel => HighestUnlocked;
        public static bool CampaignComplete => StarsFor(GameConfig.CampaignLevelCount) > 0;

        /// <summary>Records a result. Keeps the best star count. Returns true if this improved it.</summary>
        public static bool Record(int level, int starsWon)
        {
            if (level < 1 || level > GameConfig.CampaignLevelCount || starsWon <= 0) return false;
            starsWon = Mathf.Clamp(starsWon, 1, 3);
            if (StarsFor(level) >= starsWon) return false;
            SetDigit(level, starsWon);
            Save();
            return true;
        }

        // ───────────────────────────── daily ─────────────────────────────

        public static int DailyStreak => D.dailyStreak;
        public static int DailyBestStreak => D.dailyBest;
        public static bool DailyDone(DateTime today) => D.dailyLast == DayKey(today);

        /// <summary>Streak counts consecutive days with a daily win; missing a day resets it to 1.</summary>
        public static void RecordDaily(DateTime today)
        {
            int key = DayKey(today);
            if (D.dailyLast == key) return;
            int streak = D.dailyLast == DayKey(today.AddDays(-1)) ? D.dailyStreak + 1 : 1;
            D.dailyLast = key;
            D.dailyStreak = streak;
            D.dailyBest = Mathf.Max(streak, D.dailyBest);
            Save();
        }

        /// <summary>The streak as it stands today (0 if the last win was before yesterday).</summary>
        public static int CurrentStreak(DateTime today) =>
            D.dailyLast == DayKey(today) || D.dailyLast == DayKey(today.AddDays(-1)) ? D.dailyStreak : 0;

        static int DayKey(DateTime d) => d.Year * 10000 + d.Month * 100 + d.Day;

        // ───────────────────────────── lifetime record ─────────────────────────────

        public static LifetimeStats Lifetime => D.stats;

        /// <summary>Adds a finished player battle to the lifetime record.</summary>
        public static void RecordBattle(bool won, float seconds, int sent, int taken, int defeated, int upgrades,
                                        bool flawless = false, bool daily = false)
        {
            var s = D.stats;
            s.battles++;
            if (won && flawless) s.flawlessWins++;
            if (won && seconds < 60f) s.quickWins++;
            if (won && daily) s.dailyWins++;
            if (won) { s.wins++; s.fastestWin = s.fastestWin <= 0f ? seconds : Mathf.Min(s.fastestWin, seconds); }
            else s.losses++;
            s.troopsSent += sent;
            s.buildingsTaken += taken;
            s.enemiesDefeated += defeated;
            s.upgrades += upgrades;
            s.secondsPlayed += seconds;
            Save();
        }

        static void Save()
        {
            SaveSystem.MarkDirty();
            Changed?.Invoke();
        }

        public static void ResetAll()
        {
            var d = D;
            d.stars = "";
            d.dailyLast = d.dailyStreak = d.dailyBest = 0;
            d.stats = new LifetimeStats();
            Save();
        }

        internal static void NotifyReset() => Changed?.Invoke();

        /// <summary>Forgets the in-memory save so the next read comes from disk (tests).</summary>
        public static void ReloadForTests()
        {
            SaveSystem.Flush();
            SaveSystem.UseDirectory(SaveSystem.Directory);
        }

        /// <summary>Test helper: unlock up to a level by giving one star to everything before it.</summary>
        public static void UnlockThrough(int level)
        {
            for (int i = 1; i < level && i <= GameConfig.CampaignLevelCount; i++) if (StarsFor(i) == 0) SetDigit(i, 1);
            Save();
        }
    }
}
