package com.ca.integration.eif;

import java.util.Queue;

public class Heartbeat implements Runnable
{
	private HeartbeatEvent hbEvent;
	private Queue<SourceEvent> q;

	public Heartbeat(Queue<SourceEvent> q, int hbEventID)
	{
		this.q = q;
		this.hbEvent = new HeartbeatEvent(hbEventID);
	}

	public void run()
	{
		while (true)
		{
			this.q.add(this.hbEvent);
			try
			{
				Thread.sleep(30000L);
			}
			catch (InterruptedException e)
			{
				e.printStackTrace();
			}
		}
	}
}
