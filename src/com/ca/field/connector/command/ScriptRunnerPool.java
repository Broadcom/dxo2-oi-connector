package com.ca.field.connector.command;

import java.util.concurrent.*;

import org.apache.log4j.Logger;

public class ScriptRunnerPool {

    private final BlockingQueue<Callable<Integer>> taskQueue;
    private final WorkerThread[] threads;
    private volatile boolean shutdown = false;
    ExecutorService executor;

    /**
     * Creates a thread pool with the given number of threads.
     * @param poolSize The number of threads in the pool.
     */
    public ScriptRunnerPool(int poolSize) {
        this.taskQueue = new LinkedBlockingQueue<Callable<Integer>>(100);
        this.threads = new WorkerThread[poolSize];

        for (int i = 0; i < poolSize; i++) {
            threads[i] = new WorkerThread();
            threads[i].setName( "CommandRunner-" + i );
            threads[i].start();
        }
        
        executor = Executors.newFixedThreadPool( poolSize );
    }

    /**
     * Submits a task to the thread pool.
     * @param task The Runnable task to be executed.
     */
    public boolean submit(Callable<Integer> task) {
    	boolean success = false;
        if (shutdown) {
            throw new IllegalStateException("ThreadPool has been shutdown");
        }
        success = taskQueue.offer(task);
        
        return success;
    }

    /**
     * Shuts down the thread pool, preventing new tasks from being submitted.
     */
    public void shutdown() {
        this.shutdown = true;
        for (WorkerThread thread : threads) {
            thread.interrupt();
        }
    }

    /**
     * Waits for all tasks in the queue to complete and then shutdowns all threads.
     * @throws InterruptedException if the thread is interrupted while waiting.
     */
    public void awaitTermination() throws InterruptedException {
        while (!taskQueue.isEmpty()) {
            TimeUnit.MILLISECONDS.sleep(100); // Small sleep to reduce CPU usage while waiting
        }
        for (WorkerThread thread : threads) {
            thread.join();
        }
    }

    private class WorkerThread extends Thread {    	
        Logger logger = Logger.getLogger( getClass() );
    	
    	@Override
        public void run() {
            Callable<Integer> task;
            while (!shutdown) {
                try {
                    task = taskQueue.take(); // Blocks if queue is empty                    
                    Future<Integer> future = executor.submit( task );
                    Integer retval = future.get( 60, TimeUnit.SECONDS );
                } catch (InterruptedException ex) {
                    // If interrupted while waiting for task, check if shutdown is requested
                    if (shutdown) {
                        break;
                    }
                    logger.info( "Thread interrupted" );
                    Thread.currentThread().interrupt();
                } catch (ExecutionException ex2 ) {
                	logger.error( "Exception thrown by script: " + ex2.getCause().getMessage(), ex2 );
                } catch (TimeoutException ex3 ) {
                	logger.error( "Script timed out" );
                }
            }
        }
    }

    // Example usage
    public static void main(String[] args) throws InterruptedException {
        ScriptRunnerPool pool = new ScriptRunnerPool(5);

        for (int i = 0; i < 10; i++) {
            int taskId = i;
            pool.submit(() -> {
                System.out.println("Task " + taskId + " executed by thread " + Thread.currentThread().getName());
                try {
                    Thread.sleep(1000); // Simulate task duration
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return 0;
            });
        }

        pool.shutdown();
        pool.awaitTermination();
    }
}