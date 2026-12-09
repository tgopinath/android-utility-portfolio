using System.Collections.Generic;
using SiegeLines.Core;
using SiegeLines.Gameplay;
using UnityEngine;

namespace SiegeLines.AI
{
    /// <summary>
    /// Enemy commander for one AI owner. Every few seconds it defends threatened buildings,
    /// upgrades full ones, and launches the attack with the best value for its cost.
    /// Difficulty changes how often it thinks, how much margin it wants and how many
    /// buildings it combines into one attack. Seeded, so a match replays the same way.
    /// </summary>
    public class AiController
    {
        public readonly int Owner;
        public readonly Difficulty Difficulty;

        readonly Match match;
        readonly System.Random rng;
        readonly Profile p;
        float timer;
        int idleThinks;

        readonly List<Building> sources = new List<Building>();

        /// <summary>
        /// Nearest first. An in-place insertion sort: the list holds at most a couple of dozen buildings, and
        /// List.Sort allocates a wrapper on every call in Unity's runtime (found by the allocation test).
        /// </summary>
        void SortByDistance(Vector2 target)
        {
            for (int i = 1; i < sources.Count; i++)
            {
                var item = sources[i];
                float d = (item.Position - target).sqrMagnitude;
                int j = i - 1;
                while (j >= 0 && (sources[j].Position - target).sqrMagnitude > d) { sources[j + 1] = sources[j]; j--; }
                sources[j + 1] = item;
            }
        }

        struct Profile
        {
            public float interval;      // seconds between decisions
            public float jitter;        // random +/- on the interval
            public float margin;        // required attack strength vs. estimated defence
            public float reserve;       // share of each garrison kept at home
            public int maxSources;      // buildings combined into one attack
            public int attacksPerThink;
            public bool defends;
            public float upgradeChance;
            public float hesitate;      // chance to skip a decision entirely
        }

        static Profile For(Difficulty d)
        {
            switch (d)
            {
                case Difficulty.Easy:
                    return new Profile { interval = 3.4f, jitter = 1.0f, margin = 1.6f, reserve = 0.35f, maxSources = 1, attacksPerThink = 1, defends = false, upgradeChance = 0.15f, hesitate = 0.3f };
                case Difficulty.Hard:
                    return new Profile { interval = 1.2f, jitter = 0.3f, margin = 1.12f, reserve = 0.12f, maxSources = 3, attacksPerThink = 2, defends = true, upgradeChance = 0.8f, hesitate = 0f };
                default:
                    return new Profile { interval = 2.2f, jitter = 0.6f, margin = 1.3f, reserve = 0.22f, maxSources = 2, attacksPerThink = 1, defends = true, upgradeChance = 0.45f, hesitate = 0.08f };
            }
        }

        public AiController(Match match, int owner, Difficulty difficulty, int seed)
        {
            this.match = match;
            Owner = owner;
            Difficulty = difficulty;
            rng = new System.Random(seed * 7919 + owner * 31);
            p = For(difficulty);
            timer = p.interval * 0.75f; // a short grace period at the start
        }

        public void Tick(float dt)
        {
            if (match.Ended || !match.IsAlive(Owner)) return;
            timer -= dt;
            if (timer > 0f) return;
            timer = p.interval + ((float)rng.NextDouble() * 2f - 1f) * p.jitter;
            if (rng.NextDouble() < p.hesitate) return;
            Think();
        }

        /// <summary>One decision. Public so tests can drive it directly.</summary>
        public void Think()
        {
            bool acted = false;
            if (p.defends) acted |= Defend();
            acted |= TryUpgrade();
            bool attacked = false;
            for (int i = 0; i < p.attacksPerThink; i++)
            {
                if (!Attack(idleThinks)) break;
                attacked = acted = true;
            }
            // nothing worth attacking yet: move idle troops from full rear buildings to the front
            if (!attacked) acted |= Stage();
            idleThinks = attacked ? 0 : idleThinks + 1;
        }

        // ───────────────────────────── staging ─────────────────────────────

        /// <summary>Distance from a building to the nearest building that isn't ours (the "front").</summary>
        float FrontDistance(Building b)
        {
            float best = float.MaxValue;
            foreach (var o in match.Buildings)
            {
                if (o.Owner == Owner) continue;
                float d = (o.Position - b.Position).sqrMagnitude;
                if (d < best) best = d;
            }
            return Mathf.Sqrt(best);
        }

        bool IsRear(Building b)
        {
            foreach (var o in match.Buildings)
                if (o.Owner != Owner && Match.InRange(b, o)) return false;
            return true;
        }

        /// <summary>
        /// A full building wastes production. Push its spare troops to the own building in range
        /// that is closest to the front. Reinforcements may exceed capacity, so the front grows
        /// into a stack big enough to break a strong defence.
        /// </summary>
        bool Stage()
        {
            Building from = null, to = null;
            float bestGain = 1.0f; // must get at least this much closer to the front
            foreach (var s in match.Buildings)
            {
                if (s.Owner != Owner || s.TroopCount < 6) continue;
                // full buildings waste production; rear buildings (nothing hostile in range) can't attack anyway
                if (s.Troops < s.Capacity * 0.9f && !IsRear(s)) continue;
                if (match.IncomingThreat(s.Id, Owner) > 0) continue;
                float sFront = FrontDistance(s);
                foreach (var t in match.Buildings)
                {
                    if (t.Owner != Owner || t == s || !Match.InRange(s, t)) continue;
                    float gain = sFront - FrontDistance(t);
                    if (gain > bestGain) { bestGain = gain; from = s; to = t; }
                }
            }
            if (from == null) return false;
            int amount = Mathf.FloorToInt(from.TroopCount * (1f - p.reserve * 0.5f)) - 1;
            if (amount < 1) return false;
            return match.SendCount(Owner, from.Id, to.Id, amount, out _) == SendResult.Ok;
        }

        // ───────────────────────────── defence ─────────────────────────────

        bool Defend()
        {
            foreach (var b in match.Buildings)
            {
                if (b.Owner != Owner) continue;
                int threat = match.IncomingThreat(b.Id, Owner);
                if (threat <= 0) continue;
                float hold = b.Troops * b.Defense + match.IncomingTroops(b.Id, Owner) * b.Defense;
                float shortfall = threat - hold + 2f;
                if (shortfall <= 0f) continue;

                Building helper = null; float bestD = float.MaxValue;
                foreach (var h in match.Buildings)
                {
                    if (h.Owner != Owner || h == b || h.TroopCount < 4 || !Match.InRange(h, b)) continue;
                    if (match.IncomingThreat(h.Id, Owner) > 0) continue; // don't strip another front
                    float d = (h.Position - b.Position).sqrMagnitude;
                    if (d < bestD) { bestD = d; helper = h; }
                }
                if (helper == null) continue;
                int amount = Mathf.Min(helper.TroopCount - 1, Mathf.CeilToInt(shortfall / Mathf.Max(0.01f, b.Defense)));
                if (amount < 1) continue;
                match.SendCount(Owner, helper.Id, b.Id, amount, out _);
                return true;
            }
            return false;
        }

        // ───────────────────────────── economy ─────────────────────────────

        bool TryUpgrade()
        {
            foreach (var b in match.Buildings)
            {
                if (b.Owner != Owner || !b.CanUpgrade) continue;
                if (b.Troops < b.Capacity * 0.85f) continue;              // only when it's (nearly) full anyway
                if (match.IncomingThreat(b.Id, Owner) > 0) continue;
                if (rng.NextDouble() > p.upgradeChance) continue;
                return match.Upgrade(Owner, b.Id);
            }
            return false;
        }

        // ───────────────────────────── offence ─────────────────────────────

        static float ValueOf(Building t, int me)
        {
            float v;
            switch (t.Type)
            {
                case BuildingType.Headquarters: v = 3f; break;
                case BuildingType.Factory: v = 2.2f; break;
                case BuildingType.Tower: v = 1.6f; break;
                default: v = 1.5f; break;
            }
            if (t.Owner != Owners.Neutral && t.Owner != me) v *= 1.3f; // taking it also hurts a rival
            return v * (1f + 0.3f * (t.Level - 1));
        }

        /// <summary>Troops an attack must deliver to take the target, counting growth on the way and help already sent.</summary>
        float Required(Building t, float travelSeconds)
        {
            float grow = t.Owner == Owners.Neutral ? 0f : t.ProductionPerSecond * travelSeconds;
            float defenders = Mathf.Min(t.Troops + grow, Mathf.Max(t.Troops, t.Capacity));
            int ownersReinforcing = t.Owner == Owners.Neutral ? 0 : match.IncomingTroops(t.Id, t.Owner);
            float need = (defenders + ownersReinforcing) * t.Defense + 1f;
            return need - match.IncomingTroops(t.Id, Owner);
        }

        /// <param name="stuck">Decisions in a row without an attack. After 4 the AI combines every building in range;
        /// after 10 it goes all-in at 75% of the estimate, which breaks stand-offs between equal stacks.</param>
        bool Attack(int stuck)
        {
            Building bestTarget = null;
            float bestScore = 0f;
            int bestSources = 0;
            bool desperate = stuck >= 4;
            bool allIn = stuck >= 10;
            float margin = allIn ? 0.75f : desperate ? 1.02f : p.margin;

            foreach (var t in match.Buildings)
            {
                if (t.Owner == Owner) continue;

                // nearest usable sources first
                sources.Clear();
                foreach (var s in match.Buildings)
                    if (s.Owner == Owner && s.TroopCount >= 3 && Match.InRange(s, t)) sources.Add(s);
                if (sources.Count == 0) continue;
                SortByDistance(t.Position);

                float avail = 0f, farthest = 0f;
                int used = 0;
                int maxSources = desperate ? sources.Count : p.maxSources;
                for (int i = 0; i < sources.Count && used < maxSources; i++)
                {
                    avail += Spare(sources[i]);
                    farthest = Mathf.Max(farthest, Vector2.Distance(sources[i].Position, t.Position));
                    used++;
                }
                float need = Required(t, farthest / GameConfig.TroopSpeed);
                if (need <= 0f) continue;                 // already covered by troops on the way
                if (avail < need * margin) continue;

                float score = ValueOf(t, Owner) / (need + farthest * 0.6f + 1f);
                score *= 0.9f + 0.2f * (float)rng.NextDouble();
                if (score > bestScore) { bestScore = score; bestTarget = t; bestSources = used; }
            }
            if (bestTarget == null) return false;

            // re-collect and send, nearest first, until the requirement is met
            sources.Clear();
            foreach (var s in match.Buildings)
                if (s.Owner == Owner && s.TroopCount >= 3 && Match.InRange(s, bestTarget)) sources.Add(s);
            SortByDistance(bestTarget.Position);

            float farD = 0f;
            for (int i = 0; i < bestSources && i < sources.Count; i++) farD = Mathf.Max(farD, Vector2.Distance(sources[i].Position, bestTarget.Position));
            float remaining = allIn ? float.MaxValue : Required(bestTarget, farD / GameConfig.TroopSpeed) * margin;

            bool any = false;
            for (int i = 0; i < bestSources && i < sources.Count && remaining > 0f; i++)
            {
                var s = sources[i];
                int amount = Mathf.Min(Mathf.FloorToInt(Spare(s)), Mathf.CeilToInt(Mathf.Min(remaining, 100000f)));
                if (amount < 1) continue;
                if (match.SendCount(Owner, s.Id, bestTarget.Id, amount, out int sent) == SendResult.Ok)
                {
                    remaining -= sent;
                    any = true;
                }
            }
            return any;
        }

        float Spare(Building s) => Mathf.Max(0f, s.TroopCount * (1f - p.reserve) - 1f);
    }
}
