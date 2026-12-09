using SiegeLines.Core;
using UnityEngine;

namespace SiegeLines.Gameplay
{
    /// <summary>
    /// One capturable building in the simulation. Plain C#: no Unity objects, so the whole
    /// match can run inside edit-mode tests. Positions are on the XZ ground plane (x, z).
    /// </summary>
    public class Building
    {
        public readonly int Id;
        public readonly BuildingType Type;
        public readonly Vector2 Position;

        public int Owner { get; internal set; }
        public int Level { get; internal set; }

        /// <summary>Troops garrisoned here. Fractional so production accumulates smoothly.</summary>
        public float Troops { get; internal set; }

        /// <summary>Whole troops available to send or spend.</summary>
        public int TroopCount => Mathf.FloorToInt(Troops + 1e-4f);

        BuildingStats stats;
        public BuildingStats Stats => stats;

        internal float fireCooldown;

        public Building(int id, BuildingType type, Vector2 position, int owner, float troops, int level = 1)
        {
            Id = id;
            Type = type;
            Position = position;
            Owner = owner;
            Troops = Mathf.Max(0f, troops);
            Level = Mathf.Clamp(level, 1, GameConfig.MaxBuildingLevel);
            stats = BuildingStats.For(type);
        }

        public float ProductionPerSecond => stats.production * GameConfig.LevelProductionMultiplier(Level);
        public int Capacity => Mathf.RoundToInt(stats.capacity * GameConfig.LevelCapacityMultiplier(Level));
        public float Defense => stats.defense;
        public float FireRate => stats.fireRate * (1f + 0.25f * (Level - 1));
        public float FireRange => stats.fireRange;

        public bool CanUpgrade => Owner != Owners.Neutral && Level < GameConfig.MaxBuildingLevel && TroopCount >= UpgradeCost;
        public int UpgradeCost => GameConfig.UpgradeCost(Level);

        /// <summary>Neutral buildings never grow; owned ones grow until they reach capacity.</summary>
        internal void Produce(float dt)
        {
            if (Owner == Owners.Neutral) return;
            if (Troops >= Capacity) return;
            Troops = Mathf.Min(Capacity, Troops + ProductionPerSecond * dt);
        }

        internal void AddTroops(float n) => Troops = Mathf.Max(0f, Troops + n);
    }
}
