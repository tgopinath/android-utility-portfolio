using System;
using System.Collections.Generic;
using SiegeLines.Core;
using UnityEngine;

namespace SiegeLines.Gameplay
{
    public enum SendResult { Ok, NotYourBuilding, SameBuilding, OutOfRange, NoTroops, UnknownBuilding, MatchOver }

    /// <summary>
    /// The whole match simulation: production, marching squads, tower fire, combat and the
    /// win/lose rules. Deterministic for a given sequence of Tick/Send calls, and free of
    /// Unity scene objects so it runs in edit-mode tests and headless AI-vs-AI checks.
    /// </summary>
    public class Match
    {
        /// <summary>Sim step used by <see cref="Advance"/>. Fixed so results don't depend on frame rate.</summary>
        public const float Step = 1f / 30f;

        public readonly List<Building> Buildings = new List<Building>();
        public readonly List<Squad> Squads = new List<Squad>();
        public readonly LevelData Level;

        public float Elapsed { get; private set; }
        public bool Ended { get; private set; }
        /// <summary>Owner that won, or 0 while the match is running.</summary>
        public int Winner { get; private set; }
        public bool PlayerWon => Ended && Winner == Owners.Player;

        /// <summary>Instance events for the views (match-local; static GameEvents is for app-wide systems).</summary>
        public event Action<Squad> SquadSpawned;
        public event Action<Squad> SquadRemoved;
        public event Action<Building, Squad> TowerFired;
        public event Action<Building, int> Captured;           // building, previous owner
        public event Action<Building, Squad> SquadArrived;      // building, arriving squad (before it is pooled)
        public event Action<Building> Upgraded;

        readonly List<SendOrder> orders = new List<SendOrder>();
        readonly Pool<Squad> squadPool = new Pool<Squad>(() => new Squad(), s => s.Reset(), 256);
        readonly Pool<SendOrder> orderPool = new Pool<SendOrder>(() => new SendOrder(), null, 48);
        readonly Dictionary<int, Building> byId = new Dictionary<int, Building>();
        readonly bool[] alive = new bool[Owners.Max];
        int nextSquadId = 1;
        float accumulator;

        public Match(LevelData level)
        {
            Level = level ?? throw new ArgumentNullException(nameof(level));
            for (int i = 0; i < level.buildings.Count; i++)
            {
                var s = level.buildings[i];
                var b = new Building(i, s.type, new Vector2(s.x, s.z), Mathf.Clamp(s.owner, 0, Owners.Max - 1), s.troops, Mathf.Max(1, s.level));
                Buildings.Add(b);
                byId[i] = b;
            }
            // Build every route up front: a battle never pays for path-finding (or its allocations) mid-fight.
            foreach (var a in Buildings)
                foreach (var b in Buildings)
                    if (a.Id < b.Id && InRange(a, b)) RouteBetween(a.Id, b.Id);
            Squads.Capacity = 256;
        }

        public Building Get(int id) => byId.TryGetValue(id, out var b) ? b : null;

        public static bool InRange(Building a, Building b) =>
            a != null && b != null && (a.Position - b.Position).sqrMagnitude <= GameConfig.LinkRange * GameConfig.LinkRange;

        // ───────────────────────────── commands ─────────────────────────────

        /// <summary>Checks a send without changing anything.</summary>
        public SendResult CanSend(int owner, int fromId, int toId)
        {
            if (Ended) return SendResult.MatchOver;
            var from = Get(fromId); var to = Get(toId);
            if (from == null || to == null) return SendResult.UnknownBuilding;
            if (from.Owner != owner) return SendResult.NotYourBuilding;
            if (fromId == toId) return SendResult.SameBuilding;
            if (!InRange(from, to)) return SendResult.OutOfRange;
            if (from.TroopCount < 1) return SendResult.NoTroops;
            return SendResult.Ok;
        }

        /// <summary>Sends a fraction of the garrison (at least one troop). Troops leave the building at once and march out in packets.</summary>
        public SendResult Send(int owner, int fromId, int toId, float fraction, out int sent)
        {
            sent = 0;
            var r = CanSend(owner, fromId, toId);
            if (r != SendResult.Ok) return r;
            int count = Mathf.FloorToInt(Get(fromId).TroopCount * Mathf.Clamp01(fraction) + 1e-3f);
            return SendCount(owner, fromId, toId, count, out sent);
        }

        /// <summary>Sends an exact number of troops (clamped to 1..garrison).</summary>
        public SendResult SendCount(int owner, int fromId, int toId, int count, out int sent)
        {
            sent = 0;
            var r = CanSend(owner, fromId, toId);
            if (r != SendResult.Ok) return r;
            var from = Get(fromId);
            sent = Mathf.Clamp(count, 1, from.TroopCount);
            from.AddTroops(-sent);

            var o = orderPool.Get();
            o.Owner = owner; o.FromId = fromId; o.ToId = toId; o.Remaining = sent; o.Timer = 0f; o.Emitted = 0;
            orders.Add(o);
            if (!Level.demo) GameEvents.RaiseTroopsSent(owner);
            return SendResult.Ok;
        }

        public SendResult Send(int owner, int fromId, int toId, float fraction) => Send(owner, fromId, toId, fraction, out _);

        /// <summary>Spends garrison troops to raise the building one level.</summary>
        public bool Upgrade(int owner, int id)
        {
            if (Ended) return false;
            var b = Get(id);
            if (b == null || b.Owner != owner || !b.CanUpgrade) return false;
            b.AddTroops(-b.UpgradeCost);
            b.Level++;
            Upgraded?.Invoke(b);
            return true;
        }

        // ───────────────────────────── simulation ─────────────────────────────

        /// <summary>Advances by real frame time using fixed sim steps. Returns the number of steps run.</summary>
        public int Advance(float deltaTime)
        {
            accumulator += Mathf.Clamp(deltaTime, 0f, 0.25f);
            int steps = 0;
            while (accumulator >= Step - 1e-5f && !Ended) // epsilon: 60 x (1/60) must give exactly 30 steps
            {
                Tick(Step);
                accumulator -= Step;
                steps++;
            }
            return steps;
        }

        public void Tick(float dt)
        {
            if (Ended || dt <= 0f) return;
            Elapsed += dt;

            for (int i = 0; i < Buildings.Count; i++) Buildings[i].Produce(dt);
            EmitOrders(dt);
            MoveSquads(dt);
            ResolveClashes();
            TowersFire(dt);
            CheckEnd();
        }

        void EmitOrders(float dt)
        {
            for (int i = orders.Count - 1; i >= 0; i--)
            {
                var o = orders[i];
                o.Timer -= dt;
                while (o.Timer <= 0f && o.Remaining > 0)
                {
                    int n = Mathf.Min(GameConfig.TroopsPerSquad, o.Remaining);
                    o.Remaining -= n;
                    SpawnSquad(o, n);
                    o.Emitted++;
                    o.Timer += GameConfig.SquadEmitInterval;
                }
                if (o.Remaining <= 0)
                {
                    orders.RemoveAt(i);
                    orderPool.Release(o);
                }
            }
        }

        void SpawnSquad(SendOrder o, int count)
        {
            var from = Get(o.FromId); var to = Get(o.ToId);
            var s = squadPool.Get();
            s.Id = nextSquadId++;
            s.Owner = o.Owner;
            s.Count = count;
            s.FromId = o.FromId;
            s.ToId = o.ToId;
            s.Route = RouteBetween(from.Id, to.Id);
            s.Travelled = 0f;
            // alternate packets left/centre/right of the route
            int k = o.Emitted % 3;
            s.Lane = k == 0 ? 0f : (k == 1 ? 0.14f : -0.14f);
            Squads.Add(s);
            SquadSpawned?.Invoke(s);
        }

        // ───────────────────────────── routes ─────────────────────────────

        /// <summary>How far a route keeps from the centre of a building it passes (pad radius plus a little).</summary>
        public const float RouteClearance = 0.85f;

        readonly Dictionary<int, Route> routes = new Dictionary<int, Route>();

        /// <summary>Path from one building to another that bends around any building in the way. Cached.</summary>
        public Route RouteBetween(int fromId, int toId)
        {
            int key = fromId * 1024 + toId;
            if (routes.TryGetValue(key, out var r)) return r;
            // Both directions must share one path, or two columns heading at each other would pass
            // a building on opposite sides and never meet. Build it low id -> high id, reverse for the other way.
            int lo = Mathf.Min(fromId, toId), hi = Mathf.Max(fromId, toId);
            var forward = BuildRoute(Get(lo), Get(hi));
            var pts = (Vector2[])forward.Points.Clone();
            System.Array.Reverse(pts);
            var backward = new Route(pts);
            routes[lo * 1024 + hi] = forward;
            routes[hi * 1024 + lo] = backward;
            return fromId == lo ? forward : backward;
        }

        Route BuildRoute(Building from, Building to)
        {
            var pts = new List<Vector2> { from.Position, to.Position };
            for (int iter = 0; iter < 6; iter++)
            {
                // the obstacle that intrudes the most into any segment
                int seg = -1; Building worst = null; float worstDist = RouteClearance; Vector2 worstClosest = default;
                for (int i = 0; i < pts.Count - 1; i++)
                    foreach (var c in Buildings)
                    {
                        if (c == from || c == to) continue;
                        Vector2 p = ClosestOnSegment(pts[i], pts[i + 1], c.Position);
                        float d = Vector2.Distance(p, c.Position);
                        if (d < worstDist - 1e-4f) { worstDist = d; worst = c; seg = i; worstClosest = p; }
                    }
                if (worst == null) break;

                Vector2 segDir = (pts[seg + 1] - pts[seg]).normalized;
                Vector2 normal = new Vector2(-segDir.y, segDir.x);
                Vector2 away = worstClosest - worst.Position;
                // pass on the side the line already leans to; dead-centre hits go left of travel
                float side = away.sqrMagnitude > 1e-6f ? Mathf.Sign(Vector2.Dot(away, normal)) : 1f;
                Vector2 w = worst.Position + normal * side * (RouteClearance + 0.1f);
                if (!InsideMap(w)) w = worst.Position - normal * side * (RouteClearance + 0.1f);
                pts.Insert(seg + 1, w);
            }
            return new Route(pts.ToArray());
        }

        static bool InsideMap(Vector2 p) =>
            Mathf.Abs(p.x) <= GameConfig.MapHalfWidth + 0.5f && Mathf.Abs(p.y) <= GameConfig.MapHalfDepth + 0.5f;

        public static Vector2 ClosestOnSegment(Vector2 a, Vector2 b, Vector2 p)
        {
            Vector2 ab = b - a;
            float len2 = ab.sqrMagnitude;
            if (len2 < 1e-8f) return a;
            float t = Mathf.Clamp01(Vector2.Dot(p - a, ab) / len2);
            return a + ab * t;
        }

        // ───────────────────────────── squad clashes ─────────────────────────────

        /// <summary>Opposing squads closer than this fight where they stand.</summary>
        public const float ClashDistance = 0.32f;
        public int ClashesThisTick { get; private set; }

        /// <summary>Two hostile squads met on the field: position, owners, troops lost by each side.</summary>
        public event Action<Vector2, int, int, int> Clashed;

        // Uniform grid rebuilt every tick: cell heads + per-squad "next" links, no allocation.
        const float CellSize = 0.5f;
        static readonly int GridW = Mathf.CeilToInt((GameConfig.MapHalfWidth + 1.5f) * 2f / CellSize);
        static readonly int GridH = Mathf.CeilToInt((GameConfig.MapHalfDepth + 1.5f) * 2f / CellSize);
        readonly int[] cellHead = new int[GridW * GridH];
        int[] next = new int[256];
        Vector2[] squadPos = new Vector2[256];

        static int CellX(float x) => Mathf.Clamp((int)((x + GameConfig.MapHalfWidth + 1.5f) / CellSize), 0, GridW - 1);
        static int CellY(float y) => Mathf.Clamp((int)((y + GameConfig.MapHalfDepth + 1.5f) / CellSize), 0, GridH - 1);

        void ResolveClashes()
        {
            ClashesThisTick = 0;
            int n = Squads.Count;
            if (n < 2) return;
            if (next.Length < n) { next = new int[n * 2]; squadPos = new Vector2[n * 2]; }
            for (int c = 0; c < cellHead.Length; c++) cellHead[c] = -1;
            for (int i = 0; i < n; i++)
            {
                Vector2 p = Squads[i].Position;
                squadPos[i] = p;
                int cell = CellY(p.y) * GridW + CellX(p.x);
                next[i] = cellHead[cell];
                cellHead[cell] = i;
            }

            float r2 = ClashDistance * ClashDistance;
            for (int i = 0; i < n; i++)
            {
                var a = Squads[i];
                if (a.Count <= 0) continue;
                Vector2 p = squadPos[i];
                int cx = CellX(p.x), cy = CellY(p.y);
                for (int gy = Mathf.Max(0, cy - 1); gy <= Mathf.Min(GridH - 1, cy + 1) && a.Count > 0; gy++)
                    for (int gx = Mathf.Max(0, cx - 1); gx <= Mathf.Min(GridW - 1, cx + 1) && a.Count > 0; gx++)
                        for (int j = cellHead[gy * GridW + gx]; j >= 0 && a.Count > 0; j = next[j])
                        {
                            if (j <= i) continue; // each pair once
                            var b = Squads[j];
                            if (b.Count <= 0 || b.Owner == a.Owner) continue;
                            if ((squadPos[j] - p).sqrMagnitude > r2) continue;
                            int k = Mathf.Min(a.Count, b.Count);
                            a.Count -= k; b.Count -= k;
                            ClashesThisTick++;
                            Clashed?.Invoke((p + squadPos[j]) * 0.5f, a.Owner, b.Owner, k);
                        }
            }
            // remove the dead (swap-remove from the back keeps indices below i valid)
            for (int i = Squads.Count - 1; i >= 0; i--)
                if (Squads[i].Count <= 0) RemoveSquadAt(i);
        }

        void MoveSquads(float dt)
        {
            float step = GameConfig.TroopSpeed * dt;
            for (int i = Squads.Count - 1; i >= 0; i--)
            {
                var s = Squads[i];
                s.Travelled += step;
                // arrive when the squad reaches the building's edge
                if (s.Travelled >= s.Length - GameConfig.BuildingRadius * 0.6f)
                {
                    Arrive(s);
                    RemoveSquadAt(i);
                }
            }
        }

        void RemoveSquadAt(int i)
        {
            var s = Squads[i];
            int last = Squads.Count - 1;
            Squads[i] = Squads[last];
            Squads.RemoveAt(last);
            SquadRemoved?.Invoke(s);
            squadPool.Release(s);
        }

        void Arrive(Squad s)
        {
            var b = Get(s.ToId);
            if (b == null) return;
            SquadArrived?.Invoke(b, s);
            if (b.Owner == s.Owner)
            {
                b.AddTroops(s.Count); // reinforcements may exceed capacity; production pauses until it drops
                return;
            }
            Resolve(b, s.Owner, s.Count);
        }

        /// <summary>
        /// Combat: each attacker kills 1/defense defenders. If attackers outnumber the defence,
        /// the building changes hands and the survivors (in attacker units) garrison it.
        /// </summary>
        internal void Resolve(Building b, int attacker, int count)
        {
            float damage = count / Mathf.Max(0.01f, b.Defense);
            float left = b.Troops - damage;
            if (left >= 0f)
            {
                b.Troops = left;
                return;
            }
            int old = b.Owner;
            b.Owner = attacker;
            b.Troops = -left * b.Defense;
            b.fireCooldown = 0.5f;
            Captured?.Invoke(b, old);
            if (!Level.demo) GameEvents.RaiseBuildingCaptured(b.Id, old, attacker);
        }

        void TowersFire(float dt)
        {
            for (int i = 0; i < Buildings.Count; i++)
            {
                var t = Buildings[i];
                if (t.FireRate <= 0f || t.Owner == Owners.Neutral) continue;
                t.fireCooldown -= dt;
                if (t.fireCooldown > 0f) continue;

                int target = -1;
                float best = t.FireRange * t.FireRange;
                for (int j = 0; j < Squads.Count; j++)
                {
                    var s = Squads[j];
                    if (s.Owner == t.Owner) continue;
                    float d = (s.Position - t.Position).sqrMagnitude;
                    if (d <= best) { best = d; target = j; }
                }
                if (target < 0) { t.fireCooldown = 0f; continue; } // ready to fire as soon as someone walks in

                var sq = Squads[target];
                TowerFired?.Invoke(t, sq);
                sq.Count--;
                if (sq.Count <= 0) RemoveSquadAt(target);
                t.fireCooldown = 1f / t.FireRate;
            }
        }

        // ───────────────────────────── rules ─────────────────────────────

        /// <summary>An owner is still in the game while it holds a building or has troops on the move.</summary>
        public bool IsAlive(int owner)
        {
            if (owner <= Owners.Neutral || owner >= Owners.Max) return false;
            for (int i = 0; i < Buildings.Count; i++) if (Buildings[i].Owner == owner) return true;
            for (int i = 0; i < Squads.Count; i++) if (Squads[i].Owner == owner) return true;
            for (int i = 0; i < orders.Count; i++) if (orders[i].Owner == owner) return true;
            return false;
        }

        void CheckEnd()
        {
            int count = 0, last = 0;
            for (int o = 1; o < Owners.Max; o++)
            {
                alive[o] = IsAlive(o);
                if (alive[o]) { count++; last = o; }
            }
            bool playerInGame = PlayerTakesPart();
            if (playerInGame && !alive[Owners.Player])
            {
                Finish(count == 1 ? last : -1);
                return;
            }
            if (count <= 1) Finish(count == 1 ? last : -1);
        }

        bool PlayerTakesPart()
        {
            for (int i = 0; i < Level.buildings.Count; i++) if (Level.buildings[i].owner == Owners.Player) return true;
            return false;
        }

        void Finish(int winner)
        {
            Ended = true;
            Winner = winner;
            if (PlayerTakesPart() && !Level.demo) GameEvents.RaiseMatchEnded(winner == Owners.Player);
        }

        // ───────────────────────────── queries for AI and UI ─────────────────────────────

        public int TotalTroops(int owner)
        {
            float t = 0f;
            for (int i = 0; i < Buildings.Count; i++) if (Buildings[i].Owner == owner) t += Buildings[i].Troops;
            for (int i = 0; i < Squads.Count; i++) if (Squads[i].Owner == owner) t += Squads[i].Count;
            for (int i = 0; i < orders.Count; i++) if (orders[i].Owner == owner) t += orders[i].Remaining;
            return Mathf.FloorToInt(t);
        }

        public int BuildingCount(int owner)
        {
            int n = 0;
            for (int i = 0; i < Buildings.Count; i++) if (Buildings[i].Owner == owner) n++;
            return n;
        }

        /// <summary>Troops of a given owner already heading to a building (squads plus packets still leaving).</summary>
        public int IncomingTroops(int toId, int owner)
        {
            int n = 0;
            for (int i = 0; i < Squads.Count; i++) if (Squads[i].ToId == toId && Squads[i].Owner == owner) n += Squads[i].Count;
            for (int i = 0; i < orders.Count; i++) if (orders[i].ToId == toId && orders[i].Owner == owner) n += orders[i].Remaining;
            return n;
        }

        /// <summary>Enemy troops of any other owner heading to a building.</summary>
        public int IncomingThreat(int toId, int defender)
        {
            int n = 0;
            for (int i = 0; i < Squads.Count; i++) if (Squads[i].ToId == toId && Squads[i].Owner != defender) n += Squads[i].Count;
            for (int i = 0; i < orders.Count; i++) if (orders[i].ToId == toId && orders[i].Owner != defender) n += orders[i].Remaining;
            return n;
        }

        // ───────────────────────────── save / resume ─────────────────────────────

        /// <summary>Freezes the full battle state (the view, effects and AI are rebuilt on resume).</summary>
        public MatchSnapshot Capture()
        {
            var snap = new MatchSnapshot { level = Level.Clone(), elapsed = Elapsed, nextSquadId = nextSquadId };
            foreach (var b in Buildings)
                snap.buildings.Add(new MatchSnapshot.BuildingState { owner = b.Owner, level = b.Level, troops = b.Troops, fireCooldown = b.fireCooldown });
            foreach (var q in Squads)
                snap.squads.Add(new MatchSnapshot.SquadState { id = q.Id, owner = q.Owner, count = q.Count, from = q.FromId, to = q.ToId, travelled = q.Travelled, lane = q.Lane });
            foreach (var o in orders)
                snap.orders.Add(new MatchSnapshot.OrderState { owner = o.Owner, from = o.FromId, to = o.ToId, remaining = o.Remaining, emitted = o.Emitted, timer = o.Timer });
            return snap;
        }

        /// <summary>Rebuilds a battle exactly as it was captured.</summary>
        public static Match Restore(MatchSnapshot snap)
        {
            if (snap == null || snap.level == null) throw new ArgumentException("empty snapshot");
            if (snap.buildings.Count != snap.level.buildings.Count) throw new ArgumentException("snapshot does not match its level");
            var m = new Match(snap.level.Clone());
            m.Elapsed = snap.elapsed;
            m.nextSquadId = Mathf.Max(1, snap.nextSquadId);
            for (int i = 0; i < m.Buildings.Count; i++)
            {
                var b = m.Buildings[i]; var st = snap.buildings[i];
                b.Owner = Mathf.Clamp(st.owner, 0, Owners.Max - 1);
                b.Level = Mathf.Clamp(st.level, 1, GameConfig.MaxBuildingLevel);
                b.Troops = Mathf.Max(0f, st.troops);
                b.fireCooldown = st.fireCooldown;
            }
            foreach (var st in snap.squads)
            {
                if (m.Get(st.from) == null || m.Get(st.to) == null || st.count <= 0) continue;
                var q = m.squadPool.Get();
                q.Id = st.id; q.Owner = st.owner; q.Count = st.count; q.FromId = st.from; q.ToId = st.to;
                q.Route = m.RouteBetween(st.from, st.to);
                q.Travelled = st.travelled; q.Lane = st.lane;
                m.Squads.Add(q);
            }
            foreach (var st in snap.orders)
            {
                if (m.Get(st.from) == null || m.Get(st.to) == null || st.remaining <= 0) continue;
                var o = m.orderPool.Get();
                o.Owner = st.owner; o.FromId = st.from; o.ToId = st.to; o.Remaining = st.remaining; o.Emitted = st.emitted; o.Timer = st.timer;
                m.orders.Add(o);
            }
            return m;
        }
    }
}
