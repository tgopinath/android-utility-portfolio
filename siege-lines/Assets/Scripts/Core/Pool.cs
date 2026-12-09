using System;
using System.Collections.Generic;

namespace SiegeLines.Core
{
    /// <summary>Allocation-free reuse of plain C# objects (squads, send orders, effect records).</summary>
    public class Pool<T> where T : class
    {
        readonly Stack<T> free = new Stack<T>();
        readonly Func<T> create;
        readonly Action<T> onRelease;

        public int CountFree => free.Count;
        public int CountCreated { get; private set; }

        public Pool(Func<T> create, Action<T> onRelease = null, int prewarm = 0)
        {
            this.create = create ?? throw new ArgumentNullException(nameof(create));
            this.onRelease = onRelease;
            for (int i = 0; i < prewarm; i++) { free.Push(create()); CountCreated++; }
        }

        public T Get()
        {
            if (free.Count > 0) return free.Pop();
            CountCreated++;
            return create();
        }

        public void Release(T item)
        {
            if (item == null) return;
            onRelease?.Invoke(item);
            free.Push(item);
        }
    }
}
