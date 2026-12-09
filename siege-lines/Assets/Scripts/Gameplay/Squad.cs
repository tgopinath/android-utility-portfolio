using UnityEngine;

namespace SiegeLines.Gameplay
{
    /// <summary>A packet of troops marching along a route (a short polyline) from one building to another.</summary>
    public class Squad
    {
        public int Id { get; internal set; }
        public int Owner { get; internal set; }
        public int Count { get; internal set; }
        public int FromId { get; internal set; }
        public int ToId { get; internal set; }
        public Route Route { get; internal set; }
        public float Travelled { get; internal set; }

        /// <summary>Small sideways offset so packets in a column don't stack on one line.</summary>
        public float Lane { get; internal set; }

        public Vector2 Start => Route != null ? Route.Points[0] : Vector2.zero;
        public Vector2 End => Route != null ? Route.Points[Route.Points.Length - 1] : Vector2.zero;
        public float Length => Route != null ? Route.Length : 0f;
        public float Progress => Length <= 0f ? 1f : Mathf.Clamp01(Travelled / Length);

        /// <summary>Heading of the current route segment.</summary>
        public Vector2 Direction => Route != null ? Route.DirectionAt(Travelled) : Vector2.up;

        public Vector2 Position
        {
            get
            {
                if (Route == null) return Vector2.zero;
                Vector2 dir = Route.DirectionAt(Travelled);
                Vector2 side = new Vector2(-dir.y, dir.x);
                // the lane offset fades out near both ends so troops leave and enter the building centre
                float fade = Mathf.Clamp01(Mathf.Min(Travelled, Length - Travelled) * 1.5f);
                return Route.PointAt(Travelled) + side * Lane * fade;
            }
        }

        internal void Reset()
        {
            Id = 0; Owner = 0; Count = 0; FromId = -1; ToId = -1;
            Route = null; Travelled = 0f; Lane = 0f;
        }
    }

    /// <summary>
    /// A path between two buildings: the straight line, bent with extra waypoints where it would
    /// pass through another building. Built once per building pair and shared by every squad on it.
    /// </summary>
    public class Route
    {
        public readonly Vector2[] Points;
        public readonly float[] Cumulative; // distance from the start to each point
        public float Length => Cumulative[Cumulative.Length - 1];

        public Route(Vector2[] points)
        {
            Points = points;
            Cumulative = new float[points.Length];
            for (int i = 1; i < points.Length; i++) Cumulative[i] = Cumulative[i - 1] + Vector2.Distance(points[i - 1], points[i]);
        }

        int SegmentAt(float d)
        {
            for (int i = 1; i < Points.Length - 1; i++) if (d < Cumulative[i]) return i - 1;
            return Points.Length - 2;
        }

        public Vector2 PointAt(float d)
        {
            if (Points.Length == 1) return Points[0];
            d = Mathf.Clamp(d, 0f, Length);
            int s = SegmentAt(d);
            float segLen = Cumulative[s + 1] - Cumulative[s];
            float t = segLen <= 1e-5f ? 1f : (d - Cumulative[s]) / segLen;
            return Vector2.LerpUnclamped(Points[s], Points[s + 1], t);
        }

        public Vector2 DirectionAt(float d)
        {
            if (Points.Length == 1) return Vector2.up;
            int s = SegmentAt(Mathf.Clamp(d, 0f, Length));
            Vector2 v = Points[s + 1] - Points[s];
            float m = v.magnitude;
            return m <= 1e-5f ? Vector2.up : v / m;
        }
    }

    /// <summary>Troops leaving a building over several ticks, one squad at a time.</summary>
    internal class SendOrder
    {
        public int Owner;
        public int FromId;
        public int ToId;
        public int Remaining;
        public float Timer;
        public int Emitted;
    }
}
