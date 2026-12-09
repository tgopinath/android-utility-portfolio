using System;
using System.Collections.Generic;
using SiegeLines.Core;
using UnityEngine;

namespace SiegeLines.Gameplay
{
    [Serializable]
    public struct BuildingSpec
    {
        public BuildingType type;
        public float x;
        public float z;
        public int owner;
        public int troops;
        public int level;

        public BuildingSpec(BuildingType type, float x, float z, int owner, int troops, int level = 1)
        {
            this.type = type; this.x = x; this.z = z; this.owner = owner; this.troops = troops; this.level = level;
        }
    }

    [Serializable]
    public struct AiSpec
    {
        public int owner;
        public Difficulty difficulty;
        public AiSpec(int owner, Difficulty difficulty) { this.owner = owner; this.difficulty = difficulty; }
    }

    /// <summary>Everything needed to start a match. JSON-serialisable (campaign files come in Phase 5).</summary>
    [Serializable]
    public class LevelData
    {
        public string name = "Skirmish";
        public int seed;
        public EnvironmentTheme theme = EnvironmentTheme.Grassland;
        public List<BuildingSpec> buildings = new List<BuildingSpec>();
        public List<AiSpec> ai = new List<AiSpec>();

        /// <summary>Attract-mode match behind the menu: AI on every side, no app-wide events or stats.</summary>
        public bool demo;

        /// <summary>Campaign level number (1..100), 0 for quick battles, -1 for the daily challenge.</summary>
        public int campaign;
        /// <summary>Seconds to beat for the second star (0 = not set; filled in by <see cref="Campaign"/>).</summary>
        public float par;
        /// <summary>Shown under the level name, e.g. the world.</summary>
        public string subtitle = "";

        public bool IsCampaign => campaign > 0;
        public bool IsDaily => campaign < 0;

        /// <summary>Deep copy, so a match never edits the cached definition.</summary>
        public LevelData Clone()
        {
            var c = (LevelData)MemberwiseClone();
            c.buildings = new List<BuildingSpec>(buildings);
            c.ai = new List<AiSpec>(ai);
            return c;
        }

        /// <summary>Hand-made first map: one enemy, a ring of neutrals, a tower in the middle.</summary>
        public static LevelData Demo(Difficulty difficulty = Difficulty.Medium)
        {
            var d = new LevelData { name = "First Siege", seed = 1 };
            var b = d.buildings;
            b.Add(new BuildingSpec(BuildingType.Headquarters, 0f, -6.2f, Owners.Player, 20));
            b.Add(new BuildingSpec(BuildingType.Headquarters, 0f, 6.2f, 2, 20));

            b.Add(new BuildingSpec(BuildingType.Barracks, -2.8f, -4.0f, Owners.Neutral, 8));
            b.Add(new BuildingSpec(BuildingType.Barracks, 2.8f, 4.0f, Owners.Neutral, 8));
            b.Add(new BuildingSpec(BuildingType.Factory, 2.8f, -4.0f, Owners.Neutral, 12));
            b.Add(new BuildingSpec(BuildingType.Factory, -2.8f, 4.0f, Owners.Neutral, 12));

            b.Add(new BuildingSpec(BuildingType.Barracks, -3.2f, -0.9f, Owners.Neutral, 10));
            b.Add(new BuildingSpec(BuildingType.Barracks, 3.2f, 0.9f, Owners.Neutral, 10));
            b.Add(new BuildingSpec(BuildingType.Tower, 0f, 0f, Owners.Neutral, 16));

            b.Add(new BuildingSpec(BuildingType.Barracks, 0.9f, -2.3f, Owners.Neutral, 6));
            b.Add(new BuildingSpec(BuildingType.Barracks, -0.9f, 2.3f, Owners.Neutral, 6));
            d.ai.Add(new AiSpec(2, difficulty));
            return d;
        }
    }
}
