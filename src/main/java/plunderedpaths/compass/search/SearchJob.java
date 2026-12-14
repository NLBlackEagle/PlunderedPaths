package plunderedpaths.compass.search;

/**
 * A search for the nearest instance of a target, run on the server thread a slice at a time.
 */
public abstract class SearchJob {

    private boolean found;
    private int resultX, resultZ;

    /**
     * Does work until it finishes or {@code deadline} ({@link System#nanoTime}) passes.
     * @return true when finished (found or not)
     */
    public abstract boolean step(long deadline);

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
