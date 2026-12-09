using SiegeLines.Core;
using UnityEngine;
using UnityEngine.Rendering;

namespace SiegeLines.Gameplay
{
    /// <summary>
    /// Visual-only physics on top of the simulation:
    ///  • debris: every fallen troop bursts into a few team-coloured chunks that fly, spin,
    ///    fall under gravity, bounce on the ground with friction and fade (drawn GPU instanced);
    ///  • shockwaves: an expanding ring when a building changes hands;
    ///  • camera shake on captures and big fights.
    /// None of this feeds back into the match, so gameplay stays deterministic.
    /// </summary>
    public class EffectsView : MonoBehaviour
    {
        public const int MaxDebris = 768;
        public const float Gravity = 9.8f;
        public const float Restitution = 0.35f;
        public const float GroundFriction = 0.7f;
        const float DebrisLife = 1.4f;
        const int PiecesPerTroop = 2;
        const int MaxPiecesPerBurst = 24;

        public int ActiveDebris { get; private set; }
        public int ActiveShockwaves { get; private set; }
        public float LowestDebrisY { get; private set; }

        struct Piece
        {
            public Vector3 pos, vel, angVel;
            public Quaternion rot;
            public float life, size, gravity;
            public int owner;              // palette slot: owners 0..4, then Gold
            public bool alive;
        }

        readonly Piece[] pieces = new Piece[MaxDebris];
        int cursor;
        System.Random rng = new System.Random(12345);

        /// <summary>Extra palette slot after the owners, for upgrade sparkles.</summary>
        public const int Gold = Owners.Max;
        const int Slots = Owners.Max + 1;
        readonly Matrix4x4[][] batches = new Matrix4x4[Slots][];
        readonly int[] batchCounts = new int[Slots];
        Material goldMat;
        public int SparklesSpawned { get; private set; }

        struct Wave { public Transform t; public MeshRenderer r; public float age; public Color color; public bool alive; }
        readonly Wave[] waves = new Wave[8];
        MaterialPropertyBlock mpb;

        Match match;
        CameraShake shake;

        public void Init(Match match, CameraShake shake)
        {
            this.match = match;
            this.shake = shake;
            mpb = new MaterialPropertyBlock();
            for (int i = 0; i < Slots; i++) batches[i] = new Matrix4x4[MaxDebris];
            goldMat = new Material(Materials.LowPoly) { name = "Sparkle", enableInstancing = true };
            goldMat.SetColor(Materials.TeamColorProperty, new Color(1f, 0.82f, 0.25f));

            var ringMesh = ArtFactory.Ring;
            var mat = Materials.NewUnlit(Color.white);
            for (int i = 0; i < waves.Length; i++)
            {
                var go = new GameObject("Shockwave");
                go.transform.SetParent(transform, false);
                go.AddComponent<MeshFilter>().sharedMesh = ringMesh;
                var r = go.AddComponent<MeshRenderer>();
                r.sharedMaterial = mat;
                r.shadowCastingMode = ShadowCastingMode.Off;
                r.receiveShadows = false;
                go.SetActive(false);
                waves[i] = new Wave { t = go.transform, r = r };
            }

            match.TowerFired += OnTowerFired;
            match.Clashed += OnClashed;
            match.SquadArrived += OnArrived;
            match.Captured += OnCaptured;
            match.Upgraded += OnUpgraded;
        }

        void OnDestroy()
        {
            if (match == null) return;
            match.TowerFired -= OnTowerFired;
            match.Clashed -= OnClashed;
            match.SquadArrived -= OnArrived;
            match.Captured -= OnCaptured;
            match.Upgraded -= OnUpgraded;
        }

        /// <summary>Gold chips spiral up and out of an upgraded building.</summary>
        void OnUpgraded(Building b)
        {
            var at = new Vector3(b.Position.x, 0.3f, b.Position.y);
            for (int i = 0; i < 26; i++)
            {
                float ang = i / 26f * Mathf.PI * 2f;
                ref var pc = ref pieces[cursor];
                cursor = (cursor + 1) % MaxDebris;
                pc.alive = true;
                pc.owner = Gold;
                pc.pos = at + new Vector3(Mathf.Cos(ang) * 0.45f, Rand(0f, 0.4f), Mathf.Sin(ang) * 0.45f);
                pc.vel = new Vector3(Mathf.Cos(ang) * 0.6f, Rand(1.6f, 2.6f), Mathf.Sin(ang) * 0.6f);
                pc.angVel = new Vector3(Rand(-400f, 400f), Rand(-400f, 400f), Rand(-400f, 400f));
                pc.rot = Quaternion.Euler(Rand(0f, 360f), Rand(0f, 360f), 0f);
                pc.size = Rand(0.05f, 0.09f);
                pc.life = Rand(0.8f, 1.2f);
                pc.gravity = 0.25f; // floats
            }
            SparklesSpawned += 26;
            if (shake != null) shake.Add(0.08f);
        }

        // ───────────────────────────── event hooks ─────────────────────────────

        void OnTowerFired(Building t, Squad s)
        {
            var p = s.Position;
            Vector2 push = s.Position - t.Position;
            Burst(new Vector3(p.x, 0.2f, p.y), s.Owner, 1, push.normalized * 1.5f);
        }

        void OnClashed(Vector2 at, int ownerA, int ownerB, int lost)
        {
            var p = new Vector3(at.x, 0.2f, at.y);
            Burst(p, ownerA, lost, Vector2.zero);
            Burst(p, ownerB, lost, Vector2.zero);
            if (lost >= 4 && shake != null) shake.Add(0.12f);
        }

        void OnArrived(Building b, Squad s)
        {
            if (b.Owner == s.Owner) return; // reinforcements walk in quietly
            int defendersLost = Mathf.Min(b.TroopCount, Mathf.CeilToInt(s.Count / Mathf.Max(0.01f, b.Defense)));
            var p = new Vector3(b.Position.x, 0.45f, b.Position.y);
            Vector2 back = (s.Start - s.End).normalized * 1.2f;
            Burst(p, s.Owner, s.Count, back);
            if (defendersLost > 0) Burst(p, b.Owner, defendersLost, -back);
        }

        void OnCaptured(Building b, int oldOwner)
        {
            var p = new Vector3(b.Position.x, 0.6f, b.Position.y);
            Burst(p, oldOwner, 10, Vector2.zero, 1.6f);
            Shockwave(new Vector3(b.Position.x, 0.06f, b.Position.y), Owners.ColorOf(b.Owner));
            if (shake != null) shake.Add(b.Type == BuildingType.Headquarters ? 0.55f : 0.3f);
        }

        // ───────────────────────────── debris ─────────────────────────────

        float Rand(float a, float b) => a + (float)rng.NextDouble() * (b - a);

        /// <summary>Spawns chunks for <paramref name="troops"/> fallen troops, pushed along <paramref name="push"/> (ground plane).</summary>
        public void Burst(Vector3 at, int owner, int troops, Vector2 push, float power = 1f)
        {
            int n = Mathf.Min(MaxPiecesPerBurst, Mathf.Max(1, troops) * PiecesPerTroop);
            for (int i = 0; i < n; i++)
            {
                float ang = Rand(0f, Mathf.PI * 2f);
                float spd = Rand(0.6f, 2.0f) * power;
                ref var pc = ref pieces[cursor];
                cursor = (cursor + 1) % MaxDebris; // oldest piece is recycled when full
                pc.alive = true;
                pc.owner = owner;
                pc.pos = at + new Vector3(Rand(-0.08f, 0.08f), Rand(0f, 0.1f), Rand(-0.08f, 0.08f));
                pc.vel = new Vector3(Mathf.Cos(ang) * spd + push.x, Rand(2.2f, 3.6f) * power, Mathf.Sin(ang) * spd + push.y);
                pc.angVel = new Vector3(Rand(-720f, 720f), Rand(-720f, 720f), Rand(-720f, 720f));
                pc.rot = Quaternion.Euler(Rand(0f, 360f), Rand(0f, 360f), Rand(0f, 360f));
                pc.size = Rand(0.08f, 0.14f); // big enough to read on a phone
                pc.gravity = 1f;
                pc.life = DebrisLife * Rand(0.8f, 1.15f);
            }
        }

        /// <summary>One physics step for every live chunk. Public so tests can step it without frames.</summary>
        public void Step(float dt)
        {
            int alive = 0;
            float lowest = float.MaxValue;
            for (int i = 0; i < MaxDebris; i++)
            {
                ref var pc = ref pieces[i];
                if (!pc.alive) continue;
                pc.life -= dt;
                if (pc.life <= 0f) { pc.alive = false; continue; }

                pc.vel.y -= Gravity * pc.gravity * dt;
                pc.pos += pc.vel * dt;
                float rest = pc.size * 0.5f;
                if (pc.pos.y < rest)
                {
                    pc.pos.y = rest;
                    if (pc.vel.y < 0f) pc.vel.y = -pc.vel.y * Restitution;
                    pc.vel.x *= GroundFriction; pc.vel.z *= GroundFriction;
                    pc.angVel *= GroundFriction;
                    if (pc.vel.y < 0.25f) pc.vel.y = 0f; // settle instead of micro-bouncing
                }
                pc.rot = Quaternion.Euler(pc.angVel * dt) * pc.rot;
                alive++;
                lowest = Mathf.Min(lowest, pc.pos.y - rest);
            }
            ActiveDebris = alive;
            LowestDebrisY = alive > 0 ? lowest : 0f;
        }

        void Draw()
        {
            for (int o = 0; o < Slots; o++) batchCounts[o] = 0;
            for (int i = 0; i < MaxDebris; i++)
            {
                ref var pc = ref pieces[i];
                if (!pc.alive) continue;
                float shrink = Mathf.Clamp01(pc.life / 0.35f); // shrink away during the last third of a second
                int o = Mathf.Clamp(pc.owner, 0, Slots - 1);
                batches[o][batchCounts[o]++] = Matrix4x4.TRS(pc.pos, pc.rot, Vector3.one * (pc.size * shrink));
            }
            for (int o = 0; o < Slots; o++)
            {
                int c = batchCounts[o];
                if (c == 0) continue;
                var rp = new RenderParams(o == Gold ? goldMat : Materials.ForOwner(o)) { shadowCastingMode = ShadowCastingMode.Off, receiveShadows = true };
                for (int start = 0; start < c; start += 1023)
                    Graphics.RenderMeshInstanced(rp, ArtFactory.Cube, 0, batches[o], Mathf.Min(1023, c - start), start);
            }
        }

        // ───────────────────────────── shockwaves ─────────────────────────────

        public void Shockwave(Vector3 at, Color color)
        {
            int slot = 0; float oldest = -1f;
            for (int i = 0; i < waves.Length; i++)
            {
                if (!waves[i].alive) { slot = i; oldest = float.MaxValue; break; }
                if (waves[i].age > oldest) { oldest = waves[i].age; slot = i; }
            }
            ref var w = ref waves[slot];
            w.alive = true; w.age = 0f; w.color = Color.Lerp(color, Color.white, 0.4f);
            w.t.position = at;
            w.t.gameObject.SetActive(true);
        }

        void StepWaves(float dt)
        {
            int alive = 0;
            const float duration = 0.5f;
            for (int i = 0; i < waves.Length; i++)
            {
                ref var w = ref waves[i];
                if (!w.alive) continue;
                w.age += dt;
                if (w.age >= duration) { w.alive = false; w.t.gameObject.SetActive(false); continue; }
                float k = w.age / duration;
                float ease = 1f - (1f - k) * (1f - k);
                w.t.localScale = Vector3.one * Mathf.Lerp(0.7f, 2.6f, ease);
                var c = w.color; c.a = 1f - k;
                mpb.Clear();
                mpb.SetColor(Materials.ColorProperty, c);
                w.r.SetPropertyBlock(mpb);
                alive++;
            }
            ActiveShockwaves = alive;
        }

        void LateUpdate()
        {
            float dt = Mathf.Min(Time.deltaTime, 0.05f);
            Step(dt);
            StepWaves(dt);
            Draw();
        }
    }

    /// <summary>
    /// Trauma-based camera shake: trauma decays over time and the offset grows with trauma²,
    /// so small hits barely nudge and big ones kick. Always returns exactly to the rest pose.
    /// </summary>
    public class CameraShake : MonoBehaviour
    {
        public float Trauma { get; private set; }
        public const float MaxOffset = 0.16f;
        public const float MaxRoll = 1.2f;
        const float Decay = 1.6f;

        Vector3 restPos;
        Quaternion restRot;
        bool hasRest;
        float seed;

        /// <summary>Call after moving the camera on purpose (e.g. framing a new map).</summary>
        public void SetRest()
        {
            restPos = transform.position;
            restRot = transform.rotation;
            hasRest = true;
            Trauma = 0f;
        }

        public void Add(float amount)
        {
            if (!hasRest) SetRest();
            Trauma = Mathf.Clamp01(Trauma + amount);
        }

        void Awake() => seed = Random.value * 100f;

        void LateUpdate()
        {
            if (!hasRest) return;
            if (Trauma <= 0f) { transform.SetPositionAndRotation(restPos, restRot); return; }
            Trauma = Mathf.Max(0f, Trauma - Decay * Time.deltaTime);
            float s = Trauma * Trauma;
            float t = Time.time * 22f;
            var off = new Vector3(Mathf.PerlinNoise(seed, t) - 0.5f, Mathf.PerlinNoise(seed + 1f, t) - 0.5f, 0f) * 2f * MaxOffset * s;
            float roll = (Mathf.PerlinNoise(seed + 2f, t) - 0.5f) * 2f * MaxRoll * s;
            transform.SetPositionAndRotation(restPos + restRot * off, restRot * Quaternion.Euler(0f, 0f, roll));
        }
    }
}
