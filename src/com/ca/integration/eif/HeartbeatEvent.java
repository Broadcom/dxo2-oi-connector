package com.ca.integration.eif;

public class HeartbeatEvent extends SourceEvent
{
	public HeartbeatEvent(int eventID)
	{
		super(eventID);
	}

	public String toString()
	{
		return "Heartbeat Event";
	}

}
