using System.Collections.Generic;
using SiegeLines.Core;
using UnityEngine;
using UnityEngine.Rendering;

namespace SiegeLines.Gameplay
{
    /// <summary>
    /// Draws a <see cref="Match"/>: ground, buildings with team colour and troop counts,
    /// marching soldiers (GPU instanced, one draw per owner), tower tracers and capture pops.
    /// Holds no game rules; it only reads the simulation and listens to its events.
    /// </summary>
    public class MatchView : MonoBehaviour
    {
        public Match Match { get; private set; }
        public IReadOnlyList<BuildingView> Views => views;
        public int SoldiersDrawnLastFrame { get; private set; }

        readonly List<BuildingView> views = new List<BuildingView>();
        MaterialPropertyBlock mpb; // created in Build: Unity forbids creating it in a field initializer
        Transform world;
        Font font;
        Camera cam;

        // soldiers
        Mesh soldierMesh, playerSoldierMesh;
        readonly Matrix4x4[][] batches = new Matrix4x4[Owners.Max][];
        readonly int[] batchCounts = new int[Owners.Max];
        const int BatchSize = 1023;
        const float SoldierScale = 0.22f;
        static readonly Vector2[] Formation =
        {
            new Vector2(0f, 0f), new Vector2(-0.13f, -0.12f), new Vector2(0.13f, -0.12f),
            new Vector2(-0.07f, -0.25f), new Vector2(0.07f, -0.25f),
        };

        // tracers
        GameObjectPool tracerPool;
        readonly List<Tracer> tracers = new List<Tracer>();
        Material tracerMat;
        struct Tracer { public LineRenderer lr; public float life; }

        public void Build(Match match, Camera camera)
        {
            Match = match;
            cam = camera;
            mpb = new MaterialPropertyBlock();
            font = Resources.GetBuiltinResource<Font>("LegacyRuntime.ttf");
            soldierMesh = ArtFactory.Soldier();
            playerSoldierMesh = ArtFactory.Soldier(Cosmetics.HelmetSkin); // the helmet bought in the shop
            for (int i = 0; i < Owners.Max; i++) batches[i] = new Matrix4x4[BatchSize];

            world = new GameObject("World").transform;
            world.SetParent(transform, false);
            BuildGround(match.Level.theme);
            Scenery.Build(match, world);
            Weather.Create(match.Level.theme, world);

            foreach (var b in match.Buildings) views.Add(CreateBuildingView(b));

            tracerMat = Materials.NewUnlit(Color.white);
            tracerPool = new GameObjectPool(world, CreateTracer, 8);

            match.Captured += OnCaptured;
            match.Upgraded += OnUpgraded;
            match.SquadArrived += OnArrived;
            match.TowerFired += OnTowerFired;
        }

        void OnDestroy()
        {
            if (Match == null) return;
            Match.Captured -= OnCaptured;
            Match.Upgraded -= OnUpgraded;
            Match.SquadArrived -= OnArrived;
            Match.TowerFired -= OnTowerFired;
        }

        public BuildingView ViewOf(int id) => id >= 0 && id < views.Count ? views[id] : null;

        // ───────────────────────────── ground ─────────────────────────────

        static void ThemeColors(EnvironmentTheme t, out Color a, out Color b, out Color side)
        {
            switch (t)
            {
                case EnvironmentTheme.Desert:     a = new Color(0.93f, 0.80f, 0.52f); b = new Color(0.90f, 0.76f, 0.49f); side = new Color(0.72f, 0.52f, 0.32f); break;
                case EnvironmentTheme.Snow:       a = new Color(0.93f, 0.96f, 0.99f); b = new Color(0.88f, 0.92f, 0.97f); side = new Color(0.58f, 0.64f, 0.74f); break;
                case EnvironmentTheme.Forest:     a = new Color(0.30f, 0.60f, 0.30f); b = new Color(0.28f, 0.56f, 0.28f); side = new Color(0.40f, 0.30f, 0.20f); break;
                case EnvironmentTheme.Industrial: a = new Color(0.60f, 0.62f, 0.64f); b = new Color(0.56f, 0.58f, 0.60f); side = new Color(0.38f, 0.38f, 0.40f); break;
                case EnvironmentTheme.Volcanic:   a = new Color(0.32f, 0.26f, 0.25f); b = new Color(0.29f, 0.23f, 0.22f); side = new Color(0.55f, 0.22f, 0.12f); break;
                default:                          a = new Color(0.45f, 0.78f, 0.33f); b = new Color(0.42f, 0.74f, 0.31f); side = new Color(0.55f, 0.40f, 0.27f); break;
            }
        }

        void BuildGround(EnvironmentTheme theme)
        {
            ThemeColors(theme, out var c1, out var c2, out var side);
            var gb = new MeshBuilder();
            int hx = Mathf.CeilToInt(GameConfig.MapHalfWidth) + 1, hz = Mathf.CeilToInt(GameConfig.MapHalfDepth) + 1;
            for (int x = -hx; x < hx; x++)
                for (int z = -hz; z < hz; z++)
                    gb.AddQuad(new Vector3(x, 0, z), new Vector3(x, 0, z + 1), new Vector3(x + 1, 0, z + 1), new Vector3(x + 1, 0, z),
                               ((x + z) & 1) == 0 ? c1 : c2);
            gb.AddBox(new Vector3(0, -0.41f, 0), new Vector3(hx * 2f, 0.8f, hz * 2f), new Color(side.r, side.g, side.b, 1f));
            var ground = NewRenderer("Ground", world, gb.ToMesh("Ground"), Materials.LowPoly);
            ground.receiveShadows = true;
            ground.shadowCastingMode = ShadowCastingMode.Off;
        }

        // ───────────────────────────── buildings ─────────────────────────────

        BuildingView CreateBuildingView(Building b)
        {
            var v = new BuildingView { Id = b.Id };
            var root = new GameObject($"Building {b.Id} {b.Type}").transform;
            root.SetParent(world, false);
            root.localPosition = new Vector3(b.Position.x, 0f, b.Position.y);
            v.Root = root;

            var pad = NewRenderer("Pad", root, ArtFactory.SandPad, Materials.LowPoly);
            pad.shadowCastingMode = ShadowCastingMode.Off;

            v.Body = NewRenderer("Body", root, ArtFactory.Building(b.Type, b.Level), Materials.LowPoly);
            v.BodyFilter = v.Body.GetComponent<MeshFilter>();
            v.ShownLevel = b.Level;

            var ring = NewRenderer("Ring", root, ArtFactory.Ring, Materials.NewUnlit(Color.white));
            ring.transform.localPosition = new Vector3(0, 0.05f, 0);
            ring.transform.localScale = Vector3.one * 1.05f;
            ring.shadowCastingMode = ShadowCastingMode.Off;
            ring.gameObject.SetActive(false);
            v.Ring = ring;

            var labelGo = new GameObject("Troops");
            labelGo.transform.SetParent(root, false);
            labelGo.transform.localPosition = new Vector3(0f, LabelHeight(b.Type), 0f);
            var tm = labelGo.AddComponent<TextMesh>();
            tm.font = font;
            tm.fontSize = 64;
            tm.characterSize = 0.075f;
            tm.anchor = TextAnchor.MiddleCenter;
            tm.alignment = TextAlignment.Center;
            tm.fontStyle = FontStyle.Bold;
            labelGo.GetComponent<MeshRenderer>().sharedMaterial = font.material;
            v.Label = tm;
            v.ShownTroops = -1;

            ApplyColor(v, b, 0f);
            return v;
        }

        static float LabelHeight(BuildingType t) => t == BuildingType.Tower ? 2.1f : t == BuildingType.Headquarters ? 1.9f : 1.55f;

        MeshRenderer NewRenderer(string name, Transform parent, Mesh mesh, Material mat)
        {
            var go = new GameObject(name);
            go.transform.SetParent(parent, false);
            go.AddComponent<MeshFilter>().sharedMesh = mesh;
            var r = go.AddComponent<MeshRenderer>();
            r.sharedMaterial = mat;
            return r;
        }

        void ApplyColor(BuildingView v, Building b, float flash)
        {
            mpb.Clear();
            mpb.SetColor(Materials.TeamColorProperty, Owners.ColorOf(b.Owner));
            mpb.SetFloat(FlashId, flash);
            v.Body.SetPropertyBlock(mpb);
            v.ShownOwner = b.Owner;
        }

        static readonly int FlashId = Shader.PropertyToID("_Flash");

        public void SetHighlight(int id, Color color, bool on)
        {
            var v = ViewOf(id);
            if (v == null) return;
            v.Ring.gameObject.SetActive(on);
            if (!on) return;
            mpb.Clear();
            mpb.SetColor(Materials.ColorProperty, color);
            v.Ring.SetPropertyBlock(mpb);
        }

        public void ClearHighlights()
        {
            foreach (var v in views) v.Ring.gameObject.SetActive(false);
        }

        // ───────────────────────────── events ─────────────────────────────

        void OnCaptured(Building b, int oldOwner) { var v = ViewOf(b.Id); if (v != null) { v.Pop = 1f; v.Flash = 1f; } }
        void OnUpgraded(Building b) { var v = ViewOf(b.Id); if (v != null) { v.Pop = 1f; v.Flash = 0.6f; } }
        void OnArrived(Building b, Squad s) { var v = ViewOf(b.Id); if (v != null) v.Pop = Mathf.Max(v.Pop, 0.25f); }

        void OnTowerFired(Building t, Squad s)
        {
            var go = tracerPool.Get();
            var lr = go.GetComponent<LineRenderer>();
            var from = new Vector3(t.Position.x, t.Type == BuildingType.Tower ? 1.55f : 1.2f, t.Position.y);
            var p = s.Position;
            lr.SetPosition(0, from);
            lr.SetPosition(1, new Vector3(p.x, 0.25f, p.y));
            var c = Color.Lerp(Owners.ColorOf(t.Owner), Color.white, 0.55f);
            lr.startColor = c; lr.endColor = new Color(1f, 1f, 0.85f, 1f);
            tracers.Add(new Tracer { lr = lr, life = 0.14f });
        }

        GameObject CreateTracer()
        {
            var go = new GameObject("Tracer");
            var lr = go.AddComponent<LineRenderer>();
            lr.sharedMaterial = tracerMat;
            lr.positionCount = 2;
            lr.useWorldSpace = true;
            lr.startWidth = 0.06f; lr.endWidth = 0.03f;
            lr.shadowCastingMode = ShadowCastingMode.Off;
            lr.receiveShadows = false;
            return go;
        }

        // ───────────────────────────── per frame ─────────────────────────────

        void LateUpdate()
        {
            if (Match == null || views.Count != Match.Buildings.Count) return;
            float dt = Time.deltaTime;
            Quaternion face = cam != null ? cam.transform.rotation : Quaternion.identity;

            foreach (var b in Match.Buildings)
            {
                var v = views[b.Id];
                if (v.ShownLevel != b.Level)
                {
                    v.BodyFilter.sharedMesh = ArtFactory.Building(b.Type, b.Level);
                    v.ShownLevel = b.Level;
                }
                v.Flash = Mathf.Max(0f, v.Flash - dt * 2.5f);
                v.Pop = Mathf.Max(0f, v.Pop - dt * 3f);
                ApplyColor(v, b, v.Flash);
                float s = 1f + Mathf.Sin(v.Pop * Mathf.PI) * 0.12f;
                v.Body.transform.localScale = new Vector3(s, 1f + (s - 1f) * 1.5f, s);

                int troops = b.TroopCount;
                if (troops != v.ShownTroops)
                {
                    v.Label.text = troops.ToString();
                    v.ShownTroops = troops;
                }
                v.Label.color = b.Owner == Owners.Neutral ? new Color(0.25f, 0.25f, 0.25f) : Color.Lerp(Owners.ColorOf(b.Owner), Color.black, 0.35f);
                v.Label.transform.rotation = face;
            }

            for (int i = tracers.Count - 1; i >= 0; i--)
            {
                var t = tracers[i];
                t.life -= dt;
                if (t.life <= 0f) { tracerPool.Release(t.lr.gameObject); tracers.RemoveAt(i); continue; }
                tracers[i] = t;
            }

            // selection rings breathe so the chosen buildings are obvious at a glance
            float ring = 1.05f + Mathf.Sin(Time.unscaledTime * 6f) * 0.05f;
            foreach (var v in views) if (v.Ring.gameObject.activeSelf) v.Ring.transform.localScale = Vector3.one * ring;

            DrawSoldiers();
        }

        void DrawSoldiers()
        {
            for (int o = 0; o < Owners.Max; o++) batchCounts[o] = 0;
            int total = 0;
            float time = Time.time;
            foreach (var s in Match.Squads)
            {
                Vector2 dir = s.Direction;
                Vector2 side = new Vector2(dir.y, -dir.x);
                Quaternion rot = Quaternion.LookRotation(new Vector3(dir.x, 0f, dir.y), Vector3.up);
                Vector2 c = s.Position;
                int n = Mathf.Min(s.Count, Formation.Length);
                for (int k = 0; k < n; k++)
                {
                    Vector2 f = Formation[k];
                    Vector2 p = c + side * f.x + dir * f.y;
                    float bob = Mathf.Abs(Mathf.Sin(time * 11f + s.Id * 1.7f + k)) * 0.035f;
                    int o = s.Owner;
                    if (batchCounts[o] == BatchSize) Flush(o);
                    batches[o][batchCounts[o]++] = Matrix4x4.TRS(new Vector3(p.x, bob, p.y), rot, Vector3.one * SoldierScale);
                    total++;
                }
            }
            for (int o = 0; o < Owners.Max; o++) if (batchCounts[o] > 0) Flush(o);
            SoldiersDrawnLastFrame = total;
        }

        void Flush(int owner)
        {
            var rp = new RenderParams(Materials.ForOwner(owner)) { shadowCastingMode = ShadowCastingMode.On, receiveShadows = true };
            Graphics.RenderMeshInstanced(rp, owner == Owners.Player ? playerSoldierMesh : soldierMesh, 0, batches[owner], batchCounts[owner]);
            batchCounts[owner] = 0;
        }

        /// <summary>Building whose pad is under a ground point, or -1. Generous radius for fingers.</summary>
        public int BuildingAt(Vector2 groundPoint, float radius = 0.85f)
        {
            int best = -1;
            float bestD = radius * radius;
            foreach (var b in Match.Buildings)
            {
                float d = (b.Position - groundPoint).sqrMagnitude;
                if (d <= bestD) { bestD = d; best = b.Id; }
            }
            return best;
        }
    }

    /// <summary>Scene objects for one building.</summary>
    public class BuildingView
    {
        public int Id;
        public Transform Root;
        public MeshRenderer Body;
        public MeshFilter BodyFilter;
        public MeshRenderer Ring;
        public TextMesh Label;
        public int ShownTroops, ShownOwner, ShownLevel;
        public float Pop, Flash;
    }
}
