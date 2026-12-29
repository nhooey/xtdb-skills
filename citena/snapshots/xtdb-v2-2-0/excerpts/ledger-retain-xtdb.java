        if (bufRefCnt.compareAndSet(currentRefCount, currentRefCount + increment)) {
