package plunderedpaths.compass.search;

/**
 * A search for the nearest instance of a target, run on the server thread a slice at a time.
 */
public abstract class SearchJob {

    private boolean found;
    private int resultX, resultZ;
    /** Set by a step that stopped to wait for work elsewhere (another thread): try again next tick. */
    protected boolean waiting;
    /** Statistics for debug output: when the search was made, time spent in steps, tiles generated. */
    private final long startNanos = System.nanoTime();
    private long workNanos;
    protected long tilesRead;
    /** Lang key explaining the outcome for debug output (time limit reached, ...), or null. */
    protected String noteKey;

    /**
     * Does work until it finishes or {@code deadline} ({@link System#nanoTime}) passes.
     * @return true when finished (found or not)
     */
    public abstract boolean step(long deadline);

    public void addWork(long nanos) {
        workNanos += nanos;
    }

    public long getWorkNanos() {
        return workNanos;
    }

    public long getElapsedNanos() {
        return System.nanoTime() - startNanos;
    }

    public long getTilesRead() {
        return tilesRead;
    }

    public String getNoteKey() {
        return noteKey;
    }

    /** Whether the last unfinished step stopped to wait rather than for lack of time. */
    public boolean isWaiting() {
        return waiting;
    }

    protected final void setResult(int x, int z) {
        found = true;
        resultX = x;
        resultZ = z;
    }

    public boolean isFound() {
        return found;
    }

    public int getResultX() {
        return resultX;
    }

    public int getResultZ() {
        return resultZ;
    }
}
