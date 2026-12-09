using System;
using System.Collections.Generic;
using UnityEngine;

namespace SiegeLines.Core
{
    /// <summary>
    /// Coins: earned by playing (wins, stars, the daily challenge, login rewards, trophies) and
    /// spent on cosmetics. Nothing in the game can be bought that changes how a battle plays.
    /// </summary>
    public static class Wallet
    {
        public static event Action<int> Changed; // delta

        static SaveData D => SaveSystem.Data;
        public static int Coins => D.coins;
        public static int EarnedTotal => D.coinsEarnedTotal;

        public static void Add(int amount)
        {
            if (amount <= 0) return;
            D.coins += amount;
            D.coinsEarnedTotal += amount;
            SaveSystem.MarkDirty();
            Changed?.Invoke(amount);
            GameEvents.RaiseCurrencyChanged();
        }

        public static bool CanAfford(int price) => price <= D.coins;

        public static bool Spend(int price)
        {
            if (price < 0 || price > D.coins) return false;
            D.coins -= price;
            SaveSystem.MarkDirty();
            Changed?.Invoke(-price);
            GameEvents.RaiseCurrencyChanged();
            return true;
        }

        /// <summary>Coins for a finished battle. Losing still pays a little, so a hard level never feels like nothing.</summary>
        public static int RewardFor(bool won, int stars, bool campaign, bool daily, bool firstClear)
        {
            if (!won) return 3;
            int r = campaign ? 10 + 5 * stars : daily ? 40 : 15;
            if (firstClear) r += 10;
            return r;
        }
    }

    /// <summary>Seven-day login calendar. Claim once per calendar day; missing a day starts it over.</summary>
    public static class DailyReward
    {
        public static readonly int[] Calendar = { 20, 30, 40, 50, 60, 80, 150 };

        static SaveData D => SaveSystem.Data;
        static int Key(DateTime d) => d.Year * 10000 + d.Month * 100 + d.Day;

        public static bool CanClaim(DateTime today) => D.dailyRewardLast != Key(today);

        /// <summary>Which calendar day today's claim would be (0..6).</summary>
        public static int TodayIndex(DateTime today)
        {
            if (!CanClaim(today)) return D.dailyRewardIndex;
            bool continued = D.dailyRewardLast == Key(today.AddDays(-1));
            return continued ? (D.dailyRewardIndex + 1) % Calendar.Length : 0;
        }

        public static int AmountToday(DateTime today) => Calendar[TodayIndex(today)];

        /// <summary>Claims today's reward (doubled after a rewarded ad). Returns the coins given, 0 if already claimed.</summary>
        public static int Claim(DateTime today, bool doubled)
        {
            if (!CanClaim(today)) return 0;
            int i = TodayIndex(today);
            D.dailyRewardIndex = i;
            D.dailyRewardLast = Key(today);
            int amount = Calendar[i] * (doubled ? 2 : 1);
            Wallet.Add(amount);
            return amount;
        }
    }

    /// <summary>Trophies: long-term goals with a coin reward, tracked from the lifetime record and campaign stars.</summary>
    public static class Achievements
    {
        public class Def
        {
            public string Title, Description;
            public int Target, Reward;
            public Func<int> Progress;
        }

        public static readonly List<Def> All = new List<Def>
        {
            new Def { Title = "First Blood", Description = "Win a battle", Target = 1, Reward = 25, Progress = () => Progress.Lifetime.wins },
            new Def { Title = "Veteran", Description = "Win 10 battles", Target = 10, Reward = 60, Progress = () => Progress.Lifetime.wins },
            new Def { Title = "Warlord", Description = "Win 50 battles", Target = 50, Reward = 200, Progress = () => Progress.Lifetime.wins },
            new Def { Title = "Land Grab", Description = "Take 100 buildings", Target = 100, Reward = 60, Progress = () => Progress.Lifetime.buildingsTaken },
            new Def { Title = "Empire", Description = "Take 1,000 buildings", Target = 1000, Reward = 250, Progress = () => Progress.Lifetime.buildingsTaken },
            new Def { Title = "Shield Wall", Description = "Defeat 1,000 enemies", Target = 1000, Reward = 80, Progress = () => Progress.Lifetime.enemiesDefeated },
            new Def { Title = "Legion", Description = "Send 5,000 troops", Target = 5000, Reward = 80, Progress = () => Progress.Lifetime.troopsSent },
            new Def { Title = "Architect", Description = "Upgrade 25 buildings", Target = 25, Reward = 60, Progress = () => Progress.Lifetime.upgrades },
            new Def { Title = "Flawless", Description = "Win without losing a building", Target = 1, Reward = 40, Progress = () => Progress.Lifetime.flawlessWins },
            new Def { Title = "Blitz", Description = "Win a battle in under a minute", Target = 1, Reward = 40, Progress = () => Progress.Lifetime.quickWins },
            new Def { Title = "Star Collector", Description = "Earn 50 stars", Target = 50, Reward = 100, Progress = () => Progress.TotalStars },
            new Def { Title = "Perfectionist", Description = "Three-star 20 levels", Target = 20, Reward = 150, Progress = ThreeStarLevels },
            new Def { Title = "Green Vale", Description = "Finish world 1", Target = 17, Reward = 100, Progress = () => Cleared(1, 17) },
            new Def { Title = "Across the Dunes", Description = "Finish world 2", Target = 17, Reward = 120, Progress = () => Cleared(18, 34) },
            new Def { Title = "Conqueror", Description = "Finish the campaign", Target = 1, Reward = 500, Progress = () => Progress.CampaignComplete ? 1 : 0 },
            new Def { Title = "Daily Habit", Description = "Win 7 daily challenges", Target = 7, Reward = 120, Progress = () => Progress.Lifetime.dailyWins },
        };

        public static event Action<int> Unlocked;

        static SaveData D => SaveSystem.Data;

        static int ThreeStarLevels()
        {
            int n = 0;
            for (int i = 1; i <= GameConfig.CampaignLevelCount; i++) if (Progress.StarsFor(i) == 3) n++;
            return n;
        }

        static int Cleared(int first, int last)
        {
            int n = 0;
            for (int i = first; i <= last; i++) if (Progress.StarsFor(i) > 0) n++;
            return n;
        }

        static int State(int i)
        {
            var s = D.trophies ?? "";
            return i < s.Length && s[i] >= '0' && s[i] <= '2' ? s[i] - '0' : 0;
        }

        static void SetState(int i, int v)
        {
            var c = (D.trophies ?? "").PadRight(All.Count, '0').ToCharArray();
            c[i] = (char)('0' + v);
            D.trophies = new string(c);
            SaveSystem.MarkDirty();
        }

        public static int ProgressOf(int i) => Mathf.Min(All[i].Progress(), All[i].Target);
        public static bool IsUnlocked(int i) => State(i) >= 1;
        public static bool IsClaimed(int i) => State(i) == 2;
        public static int UnlockedCount { get { int n = 0; for (int i = 0; i < All.Count; i++) if (IsUnlocked(i)) n++; return n; } }
        public static int Claimable { get { int n = 0; for (int i = 0; i < All.Count; i++) if (State(i) == 1) n++; return n; } }

        /// <summary>Checks every trophy; newly earned ones unlock (and raise <see cref="Unlocked"/>). Returns how many.</summary>
        public static int Evaluate()
        {
            int fresh = 0;
            for (int i = 0; i < All.Count; i++)
            {
                if (IsUnlocked(i)) continue;
                if (All[i].Progress() >= All[i].Target)
                {
                    SetState(i, 1);
                    fresh++;
                    Unlocked?.Invoke(i);
                }
            }
            return fresh;
        }

        /// <summary>Collects an unlocked trophy's coins.</summary>
        public static int Claim(int i)
        {
            if (State(i) != 1) return 0;
            SetState(i, 2);
            Wallet.Add(All[i].Reward);
            return All[i].Reward;
        }
    }

    /// <summary>Cosmetics bought with coins: your team colour and your soldiers' helmets.</summary>
    public static class Cosmetics
    {
        public struct Item { public string Id, Name; public int Price; public Color Color; public int Helmet; }

        // Player colours are chosen to stay clearly apart from the enemy reds, golds and purples.
        public static readonly Item[] Colors =
        {
            new Item { Id = "blue", Name = "Royal Blue", Price = 0, Color = new Color(0.22f, 0.52f, 0.95f) },
            new Item { Id = "teal", Name = "Teal", Price = 300, Color = new Color(0.10f, 0.70f, 0.70f) },
            new Item { Id = "emerald", Name = "Emerald", Price = 500, Color = new Color(0.16f, 0.70f, 0.36f) },
            new Item { Id = "ice", Name = "Glacier", Price = 800, Color = new Color(0.55f, 0.80f, 1.00f) },
        };

        public static readonly Item[] Helmets =
        {
            new Item { Id = "basic", Name = "Iron Cap", Price = 0, Helmet = 0 },
            new Item { Id = "plume", Name = "Knight's Plume", Price = 250, Helmet = 1 },
            new Item { Id = "horns", Name = "Horned Helm", Price = 450, Helmet = 2 },
            new Item { Id = "crown", Name = "Royal Crown", Price = 1200, Helmet = 3 },
        };

        public static event Action Changed;

        static SaveData D => SaveSystem.Data;

        static bool Has(string list, string id) => ("," + list + ",").Contains("," + id + ",");

        public static bool OwnsColor(string id) => Has(D.ownedColors, id);
        public static bool OwnsHelmet(string id) => Has(D.ownedHelmets, id);
        public static string EquippedColor => D.color;
        public static string EquippedHelmet => D.helmet;

        public static Color PlayerColor
        {
            get { foreach (var c in Colors) if (c.Id == D.color) return c.Color; return Colors[0].Color; }
        }

        public static int HelmetSkin
        {
            get { foreach (var h in Helmets) if (h.Id == D.helmet) return h.Helmet; return 0; }
        }

        /// <summary>Buys (if needed) and equips. Returns false if it can't be afforded.</summary>
        public static bool BuyOrEquip(string id)
        {
            foreach (var c in Colors)
                if (c.Id == id)
                {
                    if (!OwnsColor(id)) { if (!Wallet.Spend(c.Price)) return false; D.ownedColors += "," + id; }
                    D.color = id;
                    Apply();
                    return true;
                }
            foreach (var h in Helmets)
                if (h.Id == id)
                {
                    if (!OwnsHelmet(id)) { if (!Wallet.Spend(h.Price)) return false; D.ownedHelmets += "," + id; }
                    D.helmet = id;
                    Apply();
                    return true;
                }
            return false;
        }

        /// <summary>Pushes the equipped colour into the game's palette.</summary>
        public static void Apply()
        {
            Owners.SetPlayerColor(PlayerColor);
            SaveSystem.MarkDirty();
            Changed?.Invoke();
        }
    }
}
