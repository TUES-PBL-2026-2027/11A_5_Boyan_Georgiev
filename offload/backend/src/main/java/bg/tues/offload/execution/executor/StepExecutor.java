package bg.tues.offload.execution.executor;

import bg.tues.offload.run.domain.StepKind;
import java.io.IOException;

/**
 * How a machine executes one kind of step. The worker only knows this interface, so a new way
 * to execute (a container, for example) is a new class and the worker does not change.
 * A machine runs one step at a time, therefore an executor has at most one running step.
 */
public interface StepExecutor {

	StepKind kind();

	/** Runs the step and waits for its end. A failing program is a normal outcome, not an exception. */
	StepOutcome execute(StepWork work) throws IOException, InterruptedException;

	/** Stops the running step, if there is one. Called from another thread; safe to repeat. */
	void cancel();

}
