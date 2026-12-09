using NUnit.Framework;
using SiegeLines.Core;
using SiegeLines.Gameplay;
using UnityEngine;

namespace SiegeLines.Tests
{
    public class PhysicsTests
    {
        [SetUp] public void Setup() => GameEvents.ResetAll();
        [TearDown] public void Teardown() => GameEvents.ResetAll();

        static void Run(Match m, float seconds)
        {
            int steps = Mathf.CeilToInt(seconds / Match.Step);
            for (int i = 0; i < steps; i++) m.Tick(Match.Step);
        }

        static float MinDistanceAlong(Route r, Vector2 p)
        {
            float best = float.MaxValue;
            for (float d = 0f; d <= r.Length; d += 0.02f) best = Mathf.Min(best, Vector2.Distance(r.PointAt(d), p));
            return best;
        }

        // ───────────────────────────── routes ─────────────────────────────

        [Test]
        public void Route_IsStraightWhenNothingIsInTheWay()
        {
            var d = new LevelData();
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, 0f, -3f, Owners.Player, 10));
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, 0f, 3f, Owners.Neutral, 10));
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, 3f, 0f, 2, 10));
            var r = new Match(d).RouteBetween(0, 1);
            Assert.AreEqual(2, r.Points.Length);
            Assert.AreEqual(6f, r.Length, 1e-4f);
        }

        [Test]
        public void Route_BendsAroundABuildingInTheWay()
        {
            var d = new LevelData();
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, 0f, -3f, Owners.Player, 10));
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, 0f, 3f, Owners.Neutral, 10));
            d.buildings.Add(new BuildingSpec(BuildingType.Tower, 0f, 0f, 2, 10)); // dead centre of the line
            var m = new Match(d);
            var r = m.RouteBetween(0, 1);
            Assert.Greater(r.Points.Length, 2);
            Assert.AreEqual(new Vector2(0f, -3f), r.Points[0]);
            Assert.AreEqual(new Vector2(0f, 3f), r.Points[r.Points.Length - 1]);
            Assert.GreaterOrEqual(MinDistanceAlong(r, Vector2.zero), Match.RouteClearance - 1e-3f);
            Assert.Greater(r.Length, 6f, "the detour is longer than the straight line");
            Assert.AreSame(r, m.RouteBetween(0, 1), "routes are cached");
        }

        [Test]
        public void Route_SquadsReallyWalkTheDetour()
        {
            var d = new LevelData();
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, 0f, -3f, Owners.Player, 5));
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, 0f, 3f, Owners.Player, 0));
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, 0f, 0f, Owners.Neutral, 10));
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, 4f, 7f, 2, 5));
            var m = new Match(d);
            m.Send(Owners.Player, 0, 1, 1f);
            float closest = float.MaxValue;
            for (int i = 0; i < 30 * 6 && m.Buildings[1].TroopCount < 5; i++)
            {
                m.Tick(Match.Step);
                foreach (var s in m.Squads) closest = Mathf.Min(closest, Vector2.Distance(s.Position, Vector2.zero));
            }
            Assert.GreaterOrEqual(closest, Match.RouteClearance - 0.15f, "troops never cut through the building (lane offset allowed)");
            Assert.GreaterOrEqual(m.Buildings[1].TroopCount, 5, "and still arrive");
        }

        [Test]
        public void Route_AvoidsEveryBuildingOnGeneratedMaps()
        {
            int bent = 0;
            for (int seed = 1; seed <= 30; seed++)
            {
                var m = new Match(LevelGenerator.Skirmish(seed, Difficulty.Medium));
                foreach (var a in m.Buildings)
                    foreach (var b in m.Buildings)
                    {
                        if (a == b || !Match.InRange(a, b)) continue;
                        var r = m.RouteBetween(a.Id, b.Id);
                        if (r.Points.Length > 2) bent++;
                        Assert.Less(r.Length, 2.2f * Vector2.Distance(a.Position, b.Position) + 1f, $"seed {seed}: {a.Id}->{b.Id} detour is absurd");
                        foreach (var c in m.Buildings)
                        {
                            if (c == a || c == b) continue;
                            Assert.GreaterOrEqual(MinDistanceAlong(r, c.Position), Match.RouteClearance - 0.05f,
                                $"seed {seed}: route {a.Id}->{b.Id} passes through building {c.Id}");
                        }
                    }
            }
            Assert.Greater(bent, 0, "some routes on generated maps do need to bend");
        }

        // ───────────────────────────── clashes ─────────────────────────────

        [Test]
        public void Clash_HeadOnColumnsCancelOut()
        {
            var d = new LevelData();
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, 0f, -3f, Owners.Player, 10));
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, 0f, 3f, 2, 6));
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, 4f, 7f, 2, 5)); // keeps the enemy alive
            var m = new Match(d);
            int lostEach = 0, playerArrived = 0, enemyArrived = 0;
            m.Clashed += (p, a, b, k) => lostEach += k;
            m.SquadArrived += (bld, s) => { if (s.Owner == Owners.Player) playerArrived += s.Count; else enemyArrived += s.Count; };
            m.Send(Owners.Player, 0, 1, 1f);
            m.Send(2, 1, 0, 1f);
            Run(m, 5f);
            Assert.AreEqual(6, lostEach, "each side loses the smaller column");
            Assert.AreEqual(4, playerArrived);
            Assert.AreEqual(0, enemyArrived);
            Assert.AreEqual(Owners.Player, m.Buildings[1].Owner, "the survivors take the emptied base");
        }

        [Test]
        public void Clash_HeadOnColumnsMeetEvenWhenTheRouteBends()
        {
            var d = new LevelData();
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, 2f, -2.6f, Owners.Player, 10));
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, -2f, 2.6f, 2, 10));
            d.buildings.Add(new BuildingSpec(BuildingType.Tower, 0f, 0f, Owners.Neutral, 10)); // forces a detour
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, 4f, 7f, 2, 5));
            var m = new Match(d);
            var there = m.RouteBetween(0, 1);
            var back = m.RouteBetween(1, 0);
            Assert.Greater(there.Points.Length, 2);
            for (int i = 0; i < there.Points.Length; i++)
                Assert.AreEqual(there.Points[i], back.Points[back.Points.Length - 1 - i], "both directions walk the same path");
            int lost = 0;
            m.Clashed += (p, a, b, k) => lost += k;
            m.Send(Owners.Player, 0, 1, 1f);
            m.Send(2, 1, 0, 1f);
            Run(m, 5f);
            Assert.AreEqual(10, lost, "equal columns meet and wipe each other out");
        }

        [Test]
        public void Clash_CrossingRoutesFightAtTheCrossing()
        {
            var d = new LevelData();
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, -3f, 0f, Owners.Player, 5));
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, 3f, 0f, Owners.Neutral, 50));
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, 0f, -3f, 2, 5));
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, 0f, 3f, Owners.Neutral, 50));
            var m = new Match(d);
            Vector2 where = new Vector2(99f, 99f);
            int lost = 0;
            m.Clashed += (p, a, b, k) => { where = p; lost += k; };
            m.Send(Owners.Player, 0, 1, 1f);
            m.Send(2, 2, 3, 1f);
            Run(m, 5f);
            Assert.AreEqual(5, lost);
            Assert.Less(where.magnitude, 0.4f, "they meet where the paths cross");
            Assert.AreEqual(50, m.Buildings[1].TroopCount, "nobody reached the far buildings");
            Assert.AreEqual(50, m.Buildings[3].TroopCount);
        }

        [Test]
        public void Clash_SameOwnerColumnsPassThroughEachOther()
        {
            var d = new LevelData();
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, 0f, -3f, Owners.Player, 10));
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, 0f, 3f, Owners.Player, 10));
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, 4f, 7f, 2, 5));
            var m = new Match(d);
            int clashes = 0, arrived = 0;
            m.Clashed += (p, a, b, k) => clashes++;
            m.SquadArrived += (bld, s) => arrived += s.Count;
            m.Send(Owners.Player, 0, 1, 1f);
            m.Send(Owners.Player, 1, 0, 1f);
            Run(m, 5f);
            Assert.AreEqual(0, clashes);
            Assert.AreEqual(20, arrived);
        }

        [Test]
        public void Clash_GridFindsPairsAcrossCellBorders()
        {
            // many parallel columns on adjacent lanes, offset so pairs straddle grid cells; totals must balance
            var d = new LevelData();
            for (int i = 0; i < 6; i++)
            {
                float x = -3.5f + i * 1.5f; // exactly on grid cell borders (cells are 0.5 wide from x = -6)
                d.buildings.Add(new BuildingSpec(BuildingType.Barracks, x, -3.1f, Owners.Player, 20));
                d.buildings.Add(new BuildingSpec(BuildingType.Barracks, x, 3.3f, 2, 20));
            }
            var m = new Match(d);
            int lost = 0;
            m.Clashed += (p, a, b, k) => lost += k;
            for (int i = 0; i < 6; i++) { m.Send(Owners.Player, i * 2, i * 2 + 1, 1f); m.Send(2, i * 2 + 1, i * 2, 1f); }
            Run(m, 6f);
            Assert.AreEqual(6 * 20, lost, "every head-on pair met; equal columns wipe each other out");
            Assert.AreEqual(0, m.Squads.Count);
        }

        [Test]
        public void Clash_IsDeterministic()
        {
            string Play()
            {
                var m = new Match(LevelData.Demo());
                var a = new SiegeLines.AI.AiController(m, 2, Difficulty.Hard, 3);
                var b = new SiegeLines.AI.AiController(m, 1, Difficulty.Hard, 4);
                int clashes = 0;
                m.Clashed += (p, x, y, k) => clashes += k;
                for (int i = 0; i < 30 * 120; i++) { a.Tick(Match.Step); b.Tick(Match.Step); m.Tick(Match.Step); }
                return clashes + "|" + m.TotalTroops(1) + "|" + m.TotalTroops(2);
            }
            Assert.AreEqual(Play(), Play());
        }

        // ───────────────────────────── visual physics ─────────────────────────────

        static EffectsView NewEffects(out GameObject go)
        {
            go = new GameObject("fx-test");
            var fx = go.AddComponent<EffectsView>();
            var d = new LevelData();
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, 0f, 0f, Owners.Player, 5));
            fx.Init(new Match(d), null);
            return fx;
        }

        [Test]
        public void Debris_FlyFallBounceAndSettleAboveTheGround()
        {
            var fx = NewEffects(out var go);
            try
            {
                fx.Burst(new Vector3(0f, 0.2f, 0f), Owners.Player, 5, Vector2.zero);
                float lowest = float.MaxValue;
                for (int i = 0; i < 60; i++)
                {
                    fx.Step(1f / 60f);
                    lowest = Mathf.Min(lowest, fx.LowestDebrisY);
                }
                Assert.AreEqual(10, fx.ActiveDebris, "2 chunks per troop, all alive after one second");
                Assert.GreaterOrEqual(lowest, -1e-4f, "chunks never sink into the ground");
                for (int i = 0; i < 60; i++) fx.Step(1f / 60f);
                Assert.AreEqual(0, fx.ActiveDebris, "chunks fade out");
            }
            finally { Object.DestroyImmediate(go); }
        }

        [Test]
        public void Debris_PoolIsBoundedAndRecyclesTheOldest()
        {
            var fx = NewEffects(out var go);
            try
            {
                for (int i = 0; i < 100; i++) fx.Burst(Vector3.up, Owners.Player, 20, Vector2.zero);
                fx.Step(1f / 60f);
                Assert.AreEqual(EffectsView.MaxDebris, fx.ActiveDebris);
            }
            finally { Object.DestroyImmediate(go); }
        }
    }
}
