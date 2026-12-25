package bg.tues.offload.execution.executor;

import bg.tues.offload.run.domain.StepKind;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Gives the step to an AI coding agent that is installed on the machine, for example
 * {@code claude -p}. The owner of the machine configures the command; a plan can never choose
 * it. The agent gets the goal, the files of the snapshot, the expected outputs and the time
 * limit. It uses the ordinary process rules by composition instead of repeating them.
 */
public class AgentExecutor implements StepExecutor {

	private final List<String> agentCommand;
	private final ProcessExecutor process = new ProcessExecutor();

	public AgentExecutor(List<String> agentCommand) {
		this.agentCommand = List.copyOf(agentCommand);
	}

	@Override
	public StepKind kind() {
		return StepKind.AGENT;
	}

	@Override
	public StepOutcome execute(StepWork work) throws IOException, InterruptedException {
		if (agentCommand.isEmpty()) {
			return StepOutcome.failed("This machine has no AI agent configured");
		}
		List<String> command = new ArrayList<>(agentCommand);
		command.add(prompt(work));
		// The agent needs its own login, which lives in the owner's home folder.
		return process.run(command, Map.of("HOME", System.getProperty("user.home")), work);
	}

	@Override
	public void cancel() {
		process.cancel();
	}

	static String prompt(StepWork work) {
		StringBuilder text = new StringBuilder("Goal: ").append(work.goal())
				.append("\nWork only inside the current folder. You have ")
				.append(work.spec().timeoutSeconds()).append(" seconds. Nobody can answer questions.");
		if (!work.spec().outputs().isEmpty()) {
			text.append("\nBefore you finish, create these files: ").append(String.join(", ", work.spec().outputs()));
		}
		return text.toString();
	}

}
