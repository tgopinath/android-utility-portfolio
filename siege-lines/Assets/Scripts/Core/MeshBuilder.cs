using System.Collections.Generic;
using UnityEngine;

namespace SiegeLines.Core
{
    /// <summary>
    /// Builds flat-shaded low-poly meshes from primitives. Every face gets its own vertices so
    /// lighting is faceted. Colour alpha 0 marks "team-tinted" geometry (see LowPoly.shader).
    /// </summary>
    public class MeshBuilder
    {
        readonly List<Vector3> verts = new List<Vector3>();
        readonly List<Vector3> normals = new List<Vector3>();
        readonly List<Color> colors = new List<Color>();
        readonly List<int> tris = new List<int>();

        /// <summary>Transform applied to every primitive added after it is set.</summary>
        public Matrix4x4 Transform = Matrix4x4.identity;

        public int VertexCount => verts.Count;
        public int TriangleCount => tris.Count / 3;

        public static Color Team(float shade = 1f) => new Color(shade, shade, shade, 0f);

        public void Clear()
        {
            verts.Clear(); normals.Clear(); colors.Clear(); tris.Clear();
            Transform = Matrix4x4.identity;
        }

        public void AddTriangle(Vector3 a, Vector3 b, Vector3 c, Color col)
        {
            a = Transform.MultiplyPoint3x4(a);
            b = Transform.MultiplyPoint3x4(b);
            c = Transform.MultiplyPoint3x4(c);
            Vector3 n = Vector3.Cross(b - a, c - a);
            if (n.sqrMagnitude < 1e-12f) return; // degenerate
            n.Normalize();
            int i = verts.Count;
            verts.Add(a); verts.Add(b); verts.Add(c);
            normals.Add(n); normals.Add(n); normals.Add(n);
            colors.Add(col); colors.Add(col); colors.Add(col);
            tris.Add(i); tris.Add(i + 1); tris.Add(i + 2);
        }

        /// <summary>Quad with clockwise winding (a,b,c,d) when seen from the front.</summary>
        public void AddQuad(Vector3 a, Vector3 b, Vector3 c, Vector3 d, Color col)
        {
            AddTriangle(a, b, c, col);
            AddTriangle(a, c, d, col);
        }

        public void AddBox(Vector3 center, Vector3 size, Color col, bool bottom = false)
        {
            Vector3 h = size * 0.5f;
            Vector3 p000 = center + new Vector3(-h.x, -h.y, -h.z);
            Vector3 p100 = center + new Vector3(h.x, -h.y, -h.z);
            Vector3 p010 = center + new Vector3(-h.x, h.y, -h.z);
            Vector3 p110 = center + new Vector3(h.x, h.y, -h.z);
            Vector3 p001 = center + new Vector3(-h.x, -h.y, h.z);
            Vector3 p101 = center + new Vector3(h.x, -h.y, h.z);
            Vector3 p011 = center + new Vector3(-h.x, h.y, h.z);
            Vector3 p111 = center + new Vector3(h.x, h.y, h.z);

            AddQuad(p010, p011, p111, p110, col);            // top
            AddQuad(p000, p010, p110, p100, col);            // front (-z)
            AddQuad(p101, p111, p011, p001, col);            // back (+z)
            AddQuad(p001, p011, p010, p000, col);            // left (-x)
            AddQuad(p100, p110, p111, p101, col);            // right (+x)
            if (bottom) AddQuad(p000, p100, p101, p001, col);
        }

        /// <summary>Faceted cylinder standing on <paramref name="baseCenter"/>.</summary>
        public void AddCylinder(Vector3 baseCenter, float radius, float height, int sides, Color col, bool capTop = true, float topRadius = -1f)
        {
            if (topRadius < 0f) topRadius = radius;
            Vector3 top = baseCenter + Vector3.up * height;
            for (int i = 0; i < sides; i++)
            {
                float a0 = (i / (float)sides) * Mathf.PI * 2f;
                float a1 = ((i + 1) / (float)sides) * Mathf.PI * 2f;
                Vector3 d0 = new Vector3(Mathf.Cos(a0), 0, Mathf.Sin(a0));
                Vector3 d1 = new Vector3(Mathf.Cos(a1), 0, Mathf.Sin(a1));
                Vector3 b0 = baseCenter + d0 * radius, b1 = baseCenter + d1 * radius;
                Vector3 t0 = top + d0 * topRadius, t1 = top + d1 * topRadius;
                AddQuad(b0, t0, t1, b1, col);
                if (capTop && topRadius > 0f) AddTriangle(top, t1, t0, col);
            }
        }

        /// <summary>Cone / pyramid (4 sides = pyramid roof).</summary>
        public void AddCone(Vector3 baseCenter, float radius, float height, int sides, Color col, float angleOffsetDeg = 0f)
        {
            Vector3 apex = baseCenter + Vector3.up * height;
            float off = angleOffsetDeg * Mathf.Deg2Rad;
            for (int i = 0; i < sides; i++)
            {
                float a0 = off + (i / (float)sides) * Mathf.PI * 2f;
                float a1 = off + ((i + 1) / (float)sides) * Mathf.PI * 2f;
                Vector3 b0 = baseCenter + new Vector3(Mathf.Cos(a0), 0, Mathf.Sin(a0)) * radius;
                Vector3 b1 = baseCenter + new Vector3(Mathf.Cos(a1), 0, Mathf.Sin(a1)) * radius;
                AddTriangle(b0, apex, b1, col);
            }
        }

        /// <summary>Flat ring on the XZ plane (selection rings, capture waves).</summary>
        public void AddRing(Vector3 center, float inner, float outer, int segments, Color col)
        {
            for (int i = 0; i < segments; i++)
            {
                float a0 = (i / (float)segments) * Mathf.PI * 2f;
                float a1 = ((i + 1) / (float)segments) * Mathf.PI * 2f;
                Vector3 d0 = new Vector3(Mathf.Cos(a0), 0, Mathf.Sin(a0));
                Vector3 d1 = new Vector3(Mathf.Cos(a1), 0, Mathf.Sin(a1));
                AddQuad(center + d0 * inner, center + d1 * inner, center + d1 * outer, center + d0 * outer, col); // faces up
            }
        }

        /// <summary>Small boxes around a circle — battlements on towers and walls.</summary>
        public void AddCrenellations(Vector3 center, float radius, int count, float size, Color col)
        {
            for (int i = 0; i < count; i++)
            {
                float a = (i / (float)count) * Mathf.PI * 2f;
                Vector3 p = center + new Vector3(Mathf.Cos(a), 0, Mathf.Sin(a)) * radius + Vector3.up * size * 0.5f;
                AddBox(p, Vector3.one * size, col);
            }
        }

        public Mesh ToMesh(string name)
        {
            var m = new Mesh { name = name };
            if (verts.Count > 65000) m.indexFormat = UnityEngine.Rendering.IndexFormat.UInt32;
            m.SetVertices(verts);
            m.SetNormals(normals);
            m.SetColors(colors);
            m.SetTriangles(tris, 0);
            m.RecalculateBounds();
            return m;
        }
    }
}
