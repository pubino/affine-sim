package affine_animate;

import java.awt.Graphics;
import java.lang.reflect.Field;
import java.util.StringJoiner;

/** Prints each iterate displayed by the original solver, including the last visible one. */
public final class AffineReference extends AffineCanvas {
    private int iteration;

    AffineReference() {
        super(new Affine() {
            @Override void appendOutput(String text) {}
        });
    }

    @Override public void paint(Graphics graphics) {
        if (paint_flag != 2) return;
        StringJoiner row = new StringJoiner(",");
        row.add("FRAME").add(Integer.toString(iteration++)).add(Double.toString(objval));
        for (double value : force) row.add(Double.toString(value));
        System.out.println(row);
    }

    public static void main(String[] args) throws ReflectiveOperationException {
        AffineReference current = new AffineReference();
        current.genprob(Double.parseDouble(args[1]), 10, args[0] + ".data");
        Field animate = AffineCanvas.class.getDeclaredField("animate");
        animate.setAccessible(true);
        animate.set(current, Thread.currentThread());
        current.run();
        System.out.println("FINAL," + current.wt);
    }
}
