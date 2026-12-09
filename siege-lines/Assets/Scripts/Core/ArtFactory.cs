using System.Collections.Generic;
using UnityEngine;

namespace SiegeLines.Core
{
    /// <summary>
    /// Original procedural low-poly art: buildings per type and level, soldiers, rings.
    /// Meshes are built once and cached. No imported models are needed.
    /// </summary>
    public static class ArtFactory
    {
        static readonly Dictionary<int, Mesh> buildingCache = new Dictionary<int, Mesh>();
        static Mesh ring, pad, cube;

        static readonly Color Stone = new Color(0.86f, 0.84f, 0.80f, 1f);
        static readonly Color StoneDark = new Color(0.66f, 0.64f, 0.62f, 1f);
        static readonly Color Wood = new Color(0.55f, 0.36f, 0.22f, 1f);
        static readonly Color Door = new Color(0.30f, 0.20f, 0.14f, 1f);
        static readonly Color Gold = new Color(0.98f, 0.80f, 0.30f, 1f);
        static readonly Color Skin = new Color(0.98f, 0.82f, 0.68f, 1f);

        public static Mesh Building(BuildingType type, int level)
        {
            level = Mathf.Clamp(level, 1, GameConfig.MaxBuildingLevel);
            int key = (int)type * 10 + level;
            if (buildingCache.TryGetValue(key, out var m) && m != null) return m;
            var b = new MeshBuilder();
            switch (type)
            {
                case BuildingType.Factory: BuildFactory(b, level); break;
                case BuildingType.Tower: BuildTower(b, level); break;
                case BuildingType.Headquarters: BuildHeadquarters(b, level); break;
                default: BuildBarracks(b, level); break;
            }
            m = b.ToMesh($"{type}_L{level}");
            buildingCache[key] = m;
            return m;
        }

        // Military base: square keep, battlements, team pyramid roof, flag pole from level 2.
        static void BuildBarracks(MeshBuilder b, int level)
        {
            float h = 0.55f + 0.12f * level;
            b.AddBox(new Vector3(0, h * 0.5f, 0), new Vector3(0.9f, h, 0.9f), Stone);
            b.AddBox(new Vector3(0, 0.16f, -0.46f), new Vector3(0.26f, 0.32f, 0.04f), Door);
            b.AddBox(new Vector3(0, h + 0.04f, 0), new Vector3(1.0f, 0.08f, 1.0f), StoneDark);
            for (int i = 0; i < 4; i++)
            {
                float x = (i % 2 == 0 ? -1 : 1) * 0.42f, z = (i < 2 ? -1 : 1) * 0.42f;
                b.AddBox(new Vector3(x, h + 0.16f, z), new Vector3(0.16f, 0.16f, 0.16f), StoneDark);
            }
            b.AddCone(new Vector3(0, h + 0.08f, 0), 0.5f, 0.42f + 0.06f * level, 4, MeshBuilder.Team(), 45f);
            if (level >= 2) AddFlag(b, new Vector3(0, h + 0.5f + 0.06f * level, 0), 0.35f);
            if (level >= 3) b.AddBox(new Vector3(0, h * 0.62f, -0.455f), new Vector3(0.5f, 0.06f, 0.03f), Gold);
        }

        // Production factory: long hall, team roof stripes, chimneys.
        static void BuildFactory(MeshBuilder b, int level)
        {
            b.AddBox(new Vector3(0, 0.25f, 0), new Vector3(1.1f, 0.5f, 0.8f), Stone);
            b.AddBox(new Vector3(0, 0.16f, -0.41f), new Vector3(0.32f, 0.32f, 0.04f), Door);
            // saw-tooth roof
            for (int i = 0; i < 3; i++)
            {
                float x = -0.37f + i * 0.37f;
                // sloped team roof (faces up/-x) and vertical glass face (faces +x)
                b.AddQuad(new Vector3(x - 0.18f, 0.5f, -0.4f), new Vector3(x - 0.18f, 0.5f, 0.4f),
                          new Vector3(x + 0.18f, 0.72f, 0.4f), new Vector3(x + 0.18f, 0.72f, -0.4f), MeshBuilder.Team());
                b.AddQuad(new Vector3(x + 0.18f, 0.5f, 0.4f), new Vector3(x + 0.18f, 0.5f, -0.4f),
                          new Vector3(x + 0.18f, 0.72f, -0.4f), new Vector3(x + 0.18f, 0.72f, 0.4f), StoneDark);
                // triangular gable ends
                b.AddTriangle(new Vector3(x - 0.18f, 0.5f, -0.4f), new Vector3(x + 0.18f, 0.72f, -0.4f), new Vector3(x + 0.18f, 0.5f, -0.4f), Stone);
                b.AddTriangle(new Vector3(x - 0.18f, 0.5f, 0.4f), new Vector3(x + 0.18f, 0.5f, 0.4f), new Vector3(x + 0.18f, 0.72f, 0.4f), Stone);
            }
            int chimneys = level;
            for (int i = 0; i < chimneys; i++)
            {
                float x = 0.35f - i * 0.25f;
                b.AddCylinder(new Vector3(x, 0.5f, 0.25f), 0.08f, 0.45f + 0.1f * i, 6, StoneDark);
                b.AddCylinder(new Vector3(x, 0.95f + 0.1f * i, 0.25f), 0.095f, 0.05f, 6, MeshBuilder.Team(0.8f));
            }
        }

        // Defensive tower: tall octagonal stone tower, battlements, pointed team roof.
        static void BuildTower(MeshBuilder b, int level)
        {
            float h = 0.95f + 0.18f * level;
            b.AddCylinder(Vector3.zero, 0.42f, h, 8, Stone, false, 0.36f);
            b.AddBox(new Vector3(0, 0.15f, -0.38f), new Vector3(0.2f, 0.3f, 0.06f), Door);
            b.AddCylinder(new Vector3(0, h, 0), 0.46f, 0.1f, 8, StoneDark);
            b.AddCrenellations(new Vector3(0, h + 0.1f, 0), 0.4f, 8, 0.12f, StoneDark);
            b.AddCone(new Vector3(0, h + 0.1f, 0), 0.34f, 0.55f + 0.05f * level, 8, MeshBuilder.Team());
            // arrow slits
            b.AddBox(new Vector3(0, h * 0.6f, -0.385f), new Vector3(0.06f, 0.16f, 0.03f), Door);
            if (level >= 2) AddFlag(b, new Vector3(0, h + 0.65f + 0.05f * level, 0), 0.3f);
            if (level >= 3) b.AddCylinder(new Vector3(0, h * 0.45f, 0), 0.405f, 0.05f, 8, Gold);
        }

        // Headquarters: central keep with four corner turrets and gold trim.
        static void BuildHeadquarters(MeshBuilder b, int level)
        {
            b.AddBox(new Vector3(0, 0.35f, 0), new Vector3(1.2f, 0.7f, 1.2f), Stone);
            b.AddBox(new Vector3(0, 0.2f, -0.61f), new Vector3(0.34f, 0.4f, 0.04f), Door);
            b.AddBox(new Vector3(0, 0.74f, 0), new Vector3(1.28f, 0.08f, 1.28f), Gold);
            float keepH = 0.55f + 0.15f * level;
            b.AddBox(new Vector3(0, 0.78f + keepH * 0.5f, 0), new Vector3(0.6f, keepH, 0.6f), Stone);
            b.AddCone(new Vector3(0, 0.78f + keepH, 0), 0.42f, 0.55f, 4, MeshBuilder.Team(), 45f);
            AddFlag(b, new Vector3(0, 0.78f + keepH + 0.55f, 0), 0.4f);
            for (int i = 0; i < 4; i++)
            {
                float x = (i % 2 == 0 ? -1 : 1) * 0.6f, z = (i < 2 ? -1 : 1) * 0.6f;
                b.AddCylinder(new Vector3(x, 0, z), 0.2f, 1.0f, 6, Stone);
                b.AddCone(new Vector3(x, 1.0f, z), 0.24f, 0.36f, 6, MeshBuilder.Team());
            }
        }

        static void AddFlag(MeshBuilder b, Vector3 top, float poleHeight)
        {
            b.AddBox(top + Vector3.up * poleHeight * 0.5f, new Vector3(0.03f, poleHeight, 0.03f), Wood);
            Vector3 p = top + Vector3.up * poleHeight;
            Vector3 a = p + new Vector3(0.015f, 0, 0), c = p + new Vector3(0.26f, -0.07f, 0), d = p + new Vector3(0.015f, -0.14f, 0);
            b.AddTriangle(a, c, d, MeshBuilder.Team());       // front
            b.AddTriangle(a, d, c, MeshBuilder.Team(0.85f));  // back (flag is two-sided)
        }

        /// <summary>Hexagonal sand pad under each building.</summary>
        public static Mesh Pad(Color sand)
        {
            var b = new MeshBuilder();
            b.AddCylinder(new Vector3(0, -0.02f, 0), 0.82f, 0.06f, 6, new Color(sand.r, sand.g, sand.b, 1f));
            return b.ToMesh("Pad");
        }

        static readonly Dictionary<int, Mesh> soldierCache = new Dictionary<int, Mesh>();
        public const int HelmetStyles = 4;

        /// <summary>
        /// Unit-height soldier with team tunic and helmet. Skins change the helmet:
        /// 0 iron cap, 1 knight's plume, 2 horned helm, 3 royal crown.
        /// </summary>
        public static Mesh Soldier(int skin = 0)
        {
            skin = Mathf.Clamp(skin, 0, HelmetStyles - 1);
            if (soldierCache.TryGetValue(skin, out var cached) && cached != null) return cached;
            var b = new MeshBuilder();
            b.AddBox(new Vector3(-0.12f, 0.15f, 0), new Vector3(0.16f, 0.3f, 0.18f), new Color(0.25f, 0.22f, 0.25f, 1f)); // legs
            b.AddBox(new Vector3(0.12f, 0.15f, 0), new Vector3(0.16f, 0.3f, 0.18f), new Color(0.25f, 0.22f, 0.25f, 1f));
            b.AddBox(new Vector3(0, 0.5f, 0), new Vector3(0.46f, 0.42f, 0.3f), MeshBuilder.Team());               // tunic
            b.AddBox(new Vector3(0, 0.84f, 0), new Vector3(0.3f, 0.28f, 0.28f), Skin);                           // head
            b.AddBox(new Vector3(0.3f, 0.6f, 0.05f), new Vector3(0.05f, 0.9f, 0.05f), Wood);                     // spear
            b.AddCone(new Vector3(0.3f, 1.05f, 0.05f), 0.06f, 0.14f, 4, Stone);
            b.AddBox(new Vector3(-0.27f, 0.5f, 0.02f), new Vector3(0.06f, 0.34f, 0.3f), MeshBuilder.Team(0.6f)); // shield
            switch (skin)
            {
                case 1: // plume
                    b.AddBox(new Vector3(0, 1.0f, 0), new Vector3(0.34f, 0.1f, 0.32f), StoneDark);
                    b.AddBox(new Vector3(0, 1.16f, -0.02f), new Vector3(0.07f, 0.24f, 0.3f), MeshBuilder.Team(1.1f));
                    break;
                case 2: // horns
                    b.AddBox(new Vector3(0, 1.0f, 0), new Vector3(0.34f, 0.12f, 0.32f), StoneDark);
                    b.Transform = Matrix4x4.TRS(new Vector3(0.2f, 1.04f, 0), Quaternion.Euler(0, 0, -55f), Vector3.one);
                    b.AddCone(Vector3.zero, 0.05f, 0.2f, 5, new Color(0.95f, 0.92f, 0.82f, 1f));
                    b.Transform = Matrix4x4.TRS(new Vector3(-0.2f, 1.04f, 0), Quaternion.Euler(0, 0, 55f), Vector3.one);
                    b.AddCone(Vector3.zero, 0.05f, 0.2f, 5, new Color(0.95f, 0.92f, 0.82f, 1f));
                    b.Transform = Matrix4x4.identity;
                    break;
                case 3: // crown
                    b.AddBox(new Vector3(0, 1.0f, 0), new Vector3(0.32f, 0.08f, 0.3f), Gold);
                    b.AddCrenellations(new Vector3(0, 1.04f, 0), 0.13f, 5, 0.07f, Gold);
                    break;
                default: // iron cap in team colour
                    b.AddBox(new Vector3(0, 1.0f, 0), new Vector3(0.34f, 0.1f, 0.32f), MeshBuilder.Team(0.75f));
                    break;
            }
            var m = b.ToMesh("Soldier" + skin);
            soldierCache[skin] = m;
            return m;
        }

        public static Mesh Ring
        {
            get
            {
                if (ring != null) return ring;
                var b = new MeshBuilder();
                b.AddRing(Vector3.zero, 0.85f, 1f, 40, Color.white);
                ring = b.ToMesh("Ring");
                return ring;
            }
        }

        public static Mesh Cube
        {
            get
            {
                if (cube != null) return cube;
                var b = new MeshBuilder();
                b.AddBox(Vector3.zero, Vector3.one, MeshBuilder.Team(), true);
                cube = b.ToMesh("Cube");
                return cube;
            }
        }

        public static Mesh SandPad
        {
            get
            {
                if (pad == null) pad = Pad(new Color(0.93f, 0.82f, 0.52f));
                return pad;
            }
        }
    }
}
