package com.ca.integration.eif.nio;

import java.nio.channels.SocketChannel;
import java.util.LinkedList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.atomic.AtomicInteger;

import org.apache.log4j.Logger;

import com.ca.integration.eif.EIFEvent;
import com.ca.integration.eif.EIFListener;
import com.ca.integration.eif.MalformedEventException;
import com.ca.integration.eif.SourceEvent;

//waits for messages to hit queue, formats them into EIF events, drops on output queue.
public class MessageWorker implements Runnable
{
	private List<ServerDataEvent> queue = new LinkedList<ServerDataEvent>();

	private BlockingQueue<SourceEvent> eventQueue;
	private static Logger log = Logger.getLogger(EIFListener.class);
	private final AtomicInteger eventid = new AtomicInteger(0);

	public MessageWorker(BlockingQueue<SourceEvent> evQueue)
	{
		this.eventQueue = evQueue;
	}

	public void processData(NioServer server, SocketChannel socket,
			String message)
	{
		log.debug( "processData:msg = \""+ message + "\"" );
		log.debug( "message length = " + message.length());
		synchronized (queue)
		{
			queue.add(new ServerDataEvent(server, socket, message));
			queue.notify();
		}
	}

	public void run()
	{
		ServerDataEvent dataEvent;

		while (true)
		{
			// Wait for data to become available
			synchronized (queue)
			{
				while (queue.isEmpty())
				{
					try
					{
						queue.wait();
					}
					catch (InterruptedException e)
					{
					}
				}
				dataEvent = (ServerDataEvent) queue.remove(0);
			}

			//parse message and queue for output
			processMessage(dataEvent.data);
		}
	}

	protected void processMessage(String m)
	{
		try
		{
			EIFEvent ev = new EIFEvent(increment(), m);
			//clean up message for logging
			String str = m.replaceAll("\\r\\n|\\r|\\n", "");
			log.info("EIF event " + ev.getEventId() + ": " + str);
			
			try
			{
				this.eventQueue.put(ev);
			}
			catch (InterruptedException e)
			{
				log.warn("Interrupted while trying to add event " + ev);
			}
			log.info("Event added to queue " + ev);
		}
		//JJM 2014-02-20 - Capture malformed messages
		catch (MalformedEventException ex) {
			log.error( "processMessage(): " + ex.getMessage() );
		}
		catch (IllegalArgumentException e)
		{
			String[] tmp = m.split(";", 2);
			log.error("Unknown event " + tmp[0] + " received");
		}

	}

	private int increment()
	{
		if (eventid.incrementAndGet() == Integer.MAX_VALUE)
		{
			eventid.set(0);
		}
		return eventid.get();
	}
}