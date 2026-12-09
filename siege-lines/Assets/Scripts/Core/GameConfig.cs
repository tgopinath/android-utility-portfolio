using UnityEngine;

namespace SiegeLines.Core
{
    /// <summary>Owner ids used everywhere. 0 = neutral, 1 = the player, 2..4 = AI factions.</summary>
    public static class Owners
    {
        public const int Neutral = 0;
        public const int Player = 1;
        public const int Max = 5;

        static readonly Color[] colors =
        {
            new Color(0.82f, 0.80f, 0.74f), // neutral: warm stone
            new Color(0.22f, 0.52f, 0.95f), // player: blue
            new Color(0.93f, 0.27f, 0.27f), // red
            new Color(0.98f, 0.80f, 0.20f), // yellow
            new Color(0.62f, 0.36f, 0.90f), // purple
        };

        static readonly string[] names = { "Neutral", "You", "Crimson", "Gold", "Violet" };

        public static Color ColorOf(int owner) => colors[Mathf.Clamp(owner, 0, Max - 1)];

        /// <summary>The player's team colour is a cosmetic choice (Shop).</summary>
        public static void SetPlayerColor(Color c)
        {
            colors[Player] = c;
            Materials.RefreshOwner(Player);
        }
        public static string NameOf(int owner) => names[Mathf.Clamp(owner, 0, Max - 1)];
    }

    public enum BuildingType { Barracks = 0, Factory = 1, Tower = 2, Headquarters = 3 }

    public enum Difficulty { Easy = 0, Medium = 1, Hard = 2 }

    public enum GameMode { Campaign = 0, Endless = 1, TimeChallenge = 2, Survival = 3, Daily = 4, Demo = 5 }

    public enum EnvironmentTheme { Grassland = 0, Desert = 1, Snow = 2, Forest = 3, Industrial = 4, Volcanic = 5 }

    /// <summary>Balance numbers for each building type. Tuned in one place.</summary>
    public struct BuildingStats
    {
        public float production;   // troops per second at level 1
        public int capacity;       // production stops at this count (level 1)
        public float defense;      // incoming enemy troops are divided by this
        public float fireRate;     // shots per second at passing enemy squads (0 = none)
        public float fireRange;

        public static BuildingStats For(BuildingType t)
        {
            switch (t)
            {
                case BuildingType.Factory:      return new BuildingStats { production = 1.8f, capacity = 30, defense = 0.85f, fireRate = 0f,   fireRange = 0f };
                case BuildingType.Tower:        return new BuildingStats { production = 0.5f, capacity = 30, defense = 1.5f,  fireRate = 1.2f, fireRange = 2.6f };
                case BuildingType.Headquarters: return new BuildingStats { production = 1.4f, capacity = 80, defense = 1.3f,  fireRate = 0.6f, fireRange = 2.2f };
                default:                        return new BuildingStats { production = 1.0f, capacity = 40, defense = 1.0f,  fireRate = 0f,   fireRange = 0f };
            }
        }
    }

    public static class GameConfig
    {
        public const string Version = "1.0.0";
        /// <summary>Android versionCode: bump for every Play upload.</summary>
        public const int VersionCode = 1;
        public const int CampaignLevelCount = 100;
        public const int MaxBuildingLevel = 3;

        // Map space (world units, XZ plane). Portrait: narrow X, tall Z.
        public const float MapHalfWidth = 4.5f;
        public const float MapHalfDepth = 8f;

        public const float LinkRange = 7.5f;        // max distance a building can send troops
        public const float TroopSpeed = 1.6f;       // world units per second
        public const int TroopsPerSquad = 5;        // troops carried by one marching packet
        public const float SquadEmitInterval = 0.1f;
        public const float BuildingRadius = 0.55f;

        public static float LevelProductionMultiplier(int level) => 1f + 0.5f * (level - 1);
        public static float LevelCapacityMultiplier(int level) => 1f + 0.5f * (level - 1);
        public static int UpgradeCost(int fromLevel) => fromLevel == 1 ? 10 : 20;

        public static readonly float[] SendFractions = { 0.25f, 0.5f, 0.75f, 1f };
    }
}
