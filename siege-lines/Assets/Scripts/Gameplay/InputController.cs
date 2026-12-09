using System.Collections.Generic;
using SiegeLines.Core;
using UnityEngine;
using UnityEngine.Rendering;

namespace SiegeLines.Gameplay
{
    /// <summary>
    /// Touch and mouse controls for the player:
    ///  • press on one of your buildings and drag; sweep over more of your buildings to add them;
    ///  • release on any other building to send troops from every selected building in range;
    ///  • double-tap one of your buildings to upgrade it.
    /// Pointer handling is split from Unity input so play-mode tests can drive it directly.
    /// </summary>
    public class InputController : MonoBehaviour
    {
        public float SendFraction = 0.5f;
        /// <summary>Show the send-range ring while a building is held (a setting).</summary>
        public bool ShowRange = true;
        public const float DoubleTapTime = 0.35f;
        const float DragThreshold = 0.35f; // world units before a press counts as a drag

        Match match;
        MatchView view;
        Camera cam;
        int player = Owners.Player;

        readonly List<int> sources = new List<int>();
        int target = -1;
        bool pressing;
        Vector2 pressPoint, pointer;
        bool dragged;

        int lastTapId = -1;
        float lastTapTime = -10f;

        // route preview lines
        readonly List<LineRenderer> lines = new List<LineRenderer>();
        Material lineMat;

        public IReadOnlyList<int> Sources => sources;
        public int Target => target;

        /// <summary>Raised after a successful send: source ids, target id, troops sent in total.</summary>
        public event System.Action<IReadOnlyList<int>, int, int> Sent;
        public event System.Action<int> UpgradedBuilding;
        /// <summary>Raised when a release on a target sent nothing, with the reason (for a HUD hint).</summary>
        public event System.Action<SendResult> Rejected;

        public void Init(Match match, MatchView view, Camera cam)
        {
            this.match = match;
            this.view = view;
            this.cam = cam;
            lineMat = Materials.NewLine(Color.white);
        }

        void Update()
        {
            if (match == null || cam == null) return;
            if (match.Ended) { Cancel(); return; }
            SendFraction = Mathf.Clamp(SendFraction, 0.05f, 1f);

            if (Input.touchCount > 0)
            {
                var t = Input.GetTouch(0);
                Vector2 p = ScreenToGround(t.position);
                if (t.phase == TouchPhase.Began) { if (!OverUi(t.fingerId)) PointerDown(p, Time.unscaledTime); }
                else if (t.phase == TouchPhase.Moved || t.phase == TouchPhase.Stationary) PointerMove(p);
                else if (t.phase == TouchPhase.Ended) PointerUp(p, Time.unscaledTime);
                else if (t.phase == TouchPhase.Canceled) Cancel();
            }
            else if (Input.mousePresent)
            {
                Vector2 p = ScreenToGround(Input.mousePosition);
                if (Input.GetMouseButtonDown(0)) { if (!OverUi(-1)) PointerDown(p, Time.unscaledTime); }
                else if (Input.GetMouseButton(0)) PointerMove(p);
                else if (Input.GetMouseButtonUp(0)) PointerUp(p, Time.unscaledTime);
            }
            UpdateLines();
        }

        /// <summary>A press that starts on a button or panel belongs to the UI, not the map.</summary>
        static bool OverUi(int pointerId)
        {
            var es = UnityEngine.EventSystems.EventSystem.current;
            return es != null && es.IsPointerOverGameObject(pointerId);
        }

        /// <summary>Screen pixel to a point on the ground plane (x, z).</summary>
        public Vector2 ScreenToGround(Vector3 screen)
        {
            var ray = cam.ScreenPointToRay(screen);
            if (Mathf.Abs(ray.direction.y) < 1e-4f) return new Vector2(ray.origin.x, ray.origin.z);
            float t = -ray.origin.y / ray.direction.y;
            var hit = ray.origin + ray.direction * Mathf.Max(0f, t);
            return new Vector2(hit.x, hit.z);
        }

        // ───────────────────────────── pointer logic ─────────────────────────────

        public void PointerDown(Vector2 ground, float time)
        {
            Cancel();
            int id = view.BuildingAt(ground);
            if (id < 0 || match.Get(id).Owner != player) return;
            pressing = true;
            dragged = false;
            pressPoint = pointer = ground;
            sources.Add(id);
            Refresh();
        }

        public void PointerMove(Vector2 ground)
        {
            if (!pressing) return;
            pointer = ground;
            if (!dragged && (ground - pressPoint).sqrMagnitude > DragThreshold * DragThreshold) dragged = true;
            if (!dragged) return;

            int id = view.BuildingAt(ground);
            target = -1;
            if (id >= 0)
            {
                // Your own building is swept into the selection and is also the destination while the
                // finger rests on it: release there to reinforce it from the others, or keep dragging.
                if (match.Get(id).Owner == player && !sources.Contains(id)) sources.Add(id);
                if (sources.Count > 1 || !sources.Contains(id)) target = id;
            }
            Refresh();
        }

        public void PointerUp(Vector2 ground, float time)
        {
            if (!pressing) return;
            PointerMove(ground);
            pressing = false;

            if (!dragged)
            {
                HandleTap(sources.Count > 0 ? sources[0] : -1, time);
                Cancel();
                return;
            }

            if (target >= 0)
            {
                int total = 0;
                foreach (var s in sources)
                {
                    if (s == target) continue;
                    if (match.Send(player, s, target, SendFraction, out int sent) == SendResult.Ok) total += sent;
                }
                if (total > 0) Sent?.Invoke(sources, target, total);
                else
                {
                    // tell the player why nothing happened: the most helpful reason wins
                    SendResult why = SendResult.OutOfRange;
                    foreach (var s in sources)
                    {
                        if (s == target) continue;
                        var r = match.CanSend(player, s, target);
                        if (r == SendResult.NoTroops) { why = r; break; }
                    }
                    Rejected?.Invoke(why);
                }
            }
            Cancel();
        }

        void HandleTap(int id, float time)
        {
            if (id < 0) return;
            if (id == lastTapId && time - lastTapTime <= DoubleTapTime)
            {
                if (match.Upgrade(player, id)) UpgradedBuilding?.Invoke(id);
                lastTapId = -1;
                return;
            }
            lastTapId = id;
            lastTapTime = time;
        }

        void OnDisable() => Cancel(); // paused or turned off: drop any half-made drag

        public void Cancel()
        {
            pressing = false;
            dragged = false;
            sources.Clear();
            target = -1;
            if (view != null) view.ClearHighlights();
            foreach (var l in lines) l.gameObject.SetActive(false);
            foreach (var r in rings) r.SetActive(false);
        }

        void Refresh()
        {
            view.ClearHighlights();
            var mine = Owners.ColorOf(player);
            foreach (var s in sources) view.SetHighlight(s, Color.Lerp(mine, Color.white, 0.35f), true);
            if (target >= 0)
            {
                bool reachable = false;
                foreach (var s in sources) if (s != target && Match.InRange(match.Get(s), match.Get(target))) { reachable = true; break; }
                view.SetHighlight(target, reachable ? new Color(1f, 0.95f, 0.6f) : new Color(1f, 0.3f, 0.3f), true);
            }
        }

        // ───────────────────────────── preview lines ─────────────────────────────

        void UpdateLines()
        {
            int used = 0, ringsUsed = 0;
            if (pressing)
            {
                // how far each selected building can send
                if (ShowRange) foreach (var s in sources) ShowRangeRing(ringsUsed++, match.Get(s).Position);
            }
            if (pressing && dragged)
            {
                Vector2 end = target >= 0 ? match.Get(target).Position : pointer;
                foreach (var s in sources)
                {
                    if (s == target) continue;
                    var from = match.Get(s);
                    bool ok = target < 0 || Match.InRange(from, match.Get(target));
                    var lr = Line(used++);
                    Vector2 a = from.Position;
                    if ((end - a).sqrMagnitude < 1e-4f) { lr.gameObject.SetActive(false); continue; }

                    // aimed and reachable: preview the real path (it bends around buildings); otherwise a straight line
                    var pts = previewPoints;
                    pts.Clear();
                    if (target >= 0 && ok) pts.AddRange(match.RouteBetween(s, target).Points);
                    else { pts.Add(a); pts.Add(end); }
                    Vector2 d0 = (pts[1] - pts[0]).normalized;
                    pts[0] = pts[0] + d0 * 0.45f; // start at the pad edge

                    lr.positionCount = pts.Count;
                    for (int i = 0; i < pts.Count; i++) lr.SetPosition(i, new Vector3(pts[i].x, 0.08f, pts[i].y));
                    var c = ok ? Color.Lerp(Owners.ColorOf(player), Color.white, 0.25f) : new Color(1f, 0.3f, 0.3f, 0.7f);
                    lr.startColor = c; lr.endColor = c;
                    lr.gameObject.SetActive(true);
                }
            }
            for (int i = used; i < lines.Count; i++) lines[i].gameObject.SetActive(false);
            for (int i = ringsUsed; i < rings.Count; i++) rings[i].SetActive(false);
        }

        readonly List<Vector2> previewPoints = new List<Vector2>(8);

        // range rings: radius = GameConfig.LinkRange around each selected building
        readonly List<GameObject> rings = new List<GameObject>();
        Mesh rangeRingMesh;
        Material rangeRingMat;
        public int VisibleRangeRings { get { int n = 0; foreach (var r in rings) if (r.activeSelf) n++; return n; } }

        void ShowRangeRing(int i, Vector2 at)
        {
            while (rings.Count <= i)
            {
                if (rangeRingMesh == null)
                {
                    var mb = new MeshBuilder();
                    mb.AddRing(Vector3.zero, GameConfig.LinkRange - 0.06f, GameConfig.LinkRange, 128, Color.white);
                    rangeRingMesh = mb.ToMesh("RangeRing");
                    var c = Owners.ColorOf(player); c.a = 0.45f;
                    rangeRingMat = Materials.NewUnlit(Color.Lerp(c, new Color(1f, 1f, 1f, 0.45f), 0.4f));
                }
                var go = new GameObject("RangeRing");
                go.transform.SetParent(transform, false);
                go.AddComponent<MeshFilter>().sharedMesh = rangeRingMesh;
                var r = go.AddComponent<MeshRenderer>();
                r.sharedMaterial = rangeRingMat;
                r.shadowCastingMode = ShadowCastingMode.Off;
                r.receiveShadows = false;
                rings.Add(go);
            }
            rings[i].transform.position = new Vector3(at.x, 0.04f, at.y);
            rings[i].SetActive(true);
        }

        LineRenderer Line(int i)
        {
            while (lines.Count <= i)
            {
                var go = new GameObject("Route");
                go.transform.SetParent(transform, false);
                var lr = go.AddComponent<LineRenderer>();
                lr.sharedMaterial = lineMat;
                lr.positionCount = 2;
                lr.useWorldSpace = true;
                lr.widthMultiplier = 0.26f;
                lr.textureMode = LineTextureMode.Tile;
                lr.alignment = LineAlignment.TransformZ;
                go.transform.rotation = Quaternion.Euler(90f, 0f, 0f); // lie flat on the ground
                lr.shadowCastingMode = ShadowCastingMode.Off;
                lr.receiveShadows = false;
                lines.Add(lr);
            }
            return lines[i];
        }
    }
}
