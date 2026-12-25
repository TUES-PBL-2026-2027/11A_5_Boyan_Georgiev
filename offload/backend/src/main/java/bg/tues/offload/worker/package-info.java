/**
 * The worker: the program that runs on every machine. It reports free resources, takes approved
 * steps from the coordinator, executes them and hands in the results. Plain Java without Spring
 * and without a database, started with {@code java -jar offload-backend.jar worker ...}.
 */
package bg.tues.offload.worker;
