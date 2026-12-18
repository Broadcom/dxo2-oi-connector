package com.ca.integration.eif;

public abstract class SourceEvent
{
	private final int eventid;

	SourceEvent(int eventid)
	{
		this.eventid = eventid;
	}

	public int getEventId()
	{
		return eventid;
	}

	public String toString()
	{
		return "Event: " + getEventId();
	}
}
