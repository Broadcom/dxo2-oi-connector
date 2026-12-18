package com.broadcom.aiops.field.utils;

import java.util.concurrent.*;
import java.util.*;

public class TimeoutExecutorService {
    private final ExecutorService executor;
    private final long taskQueueTimeout;
    private final TimeUnit taskQueueTimeoutUnit;

    public TimeoutExecutorService(ExecutorService executor, long taskQueueTimeout, TimeUnit taskQueueTimeoutUnit) {
        this.executor = executor;
        this.taskQueueTimeout = taskQueueTimeout;
        this.taskQueueTimeoutUnit = taskQueueTimeoutUnit;
    }

    public <T> Future<T> submit(Callable<T> task) throws RejectedExecutionException {
        try {
        	System.out.println( System.currentTimeMillis() + " - Submitting task");
            FutureTask<T> futureTask = new FutureTask<>(task);
            if (executor.submit(futureTask).get(taskQueueTimeout, taskQueueTimeoutUnit) == null) {
            	System.out.println( "Attempting to cancel task" );
            	if (futureTask.cancel(false))
            		throw new TimeoutException("Task did not start within the timeout.");
            	System.out.println( "Unable to cancel - proceeding with execution" );
            }
            return futureTask;
        } catch (InterruptedException | ExecutionException e) {
            Thread.currentThread().interrupt(); // Propagate interruption
            throw new RejectedExecutionException("Task was interrupted before starting.");
        } catch (TimeoutException e) {
            throw new RejectedExecutionException("Task did not start within the specified timeout.");
        }
    }

    public void shutdown() {
        executor.shutdown();
    }
    
    public static class Sleeper implements Callable<String> {
    	
    	public String call() throws Exception {
    		System.out.println( System.currentTimeMillis() + " - Starting Sleeper" );
    		Thread.sleep(10000);
    		System.out.println( System.currentTimeMillis() + " - Ending Sleeper" );
    		
    		return "Sleeper completed";
    	}
    	
    }
    
    // For Testing
    public static void main(String[] args) {
        ExecutorService baseExecutor = Executors.newFixedThreadPool(3);
        TimeoutExecutorService executor = new TimeoutExecutorService(baseExecutor, 5, TimeUnit.SECONDS); // 5 second to start

    	List<Future<String>> futures = new ArrayList<Future<String>>();
    	try {
	    	for ( int j = 0; j < 5; ++j ) {
	    		try {
		        	System.out.println( System.currentTimeMillis() );
		            Future<String> future = executor.submit( new Sleeper() );
		            futures.add( future );
		        } catch (RejectedExecutionException e) {
		            System.out.println( System.currentTimeMillis() + " - Task did not start within the task queue timeout: " + e.getMessage());
		        }
	    	}
	    	
            // Check for execution timeout
            System.out.println( System.currentTimeMillis() + " - Tasks submitted" );
            
            Thread.sleep( 15000 );
            
            for ( Future<String> f : futures ) {
            	try {
	            	String result = f.get(2, TimeUnit.SECONDS); // 2 seconds for execution
	            	System.out.println( System.currentTimeMillis() );
	            	System.out.println("Result: " + result);
		        } catch (TimeoutException e) {
		            System.out.println( System.currentTimeMillis() + " - Task execution exceeded the timeout.");
		        } catch (InterruptedException | ExecutionException e) {
		            e.printStackTrace();
		        }
            }
        
        } catch (InterruptedException e) {
            e.printStackTrace();
        } finally {
            executor.shutdown();
        }
    }
}