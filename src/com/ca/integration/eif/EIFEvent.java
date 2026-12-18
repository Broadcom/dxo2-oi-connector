package com.ca.integration.eif;

import java.util.*;
import java.util.Map.Entry;
import java.util.regex.*;

public class EIFEvent extends SourceEvent
{
	private HashMap<String, String> evVars = new HashMap<String, String>();
	private String eventType;
	private String situationName = null;
	private String hostname = null;
	private String severity = null;
	private String source = null;
	private String msg = null;

	public EIFEvent(int eventid, String inMsg)
	{
		super(eventid);

		boolean validEvent = true;
		String errorMsg = "";

		String[] params = inMsg.split(";");
				
		this.eventType = params[0];
		
		processParameters(params);
		
		//JJM 2014-02-20 - Check for malformed messages
		if ( eventType.contains( "=" )) {
			validEvent = false;
			errorMsg = "eventType is invalid; ";
		}
		if ( msg == null || "".equals( msg ) ) {
			validEvent = false;
			errorMsg += "msg is missing; ";
		}
		if ( severity == null  || "".equals( severity )) {
			validEvent = false;
			errorMsg += "severity is missing; ";
		}
		if ( hostname == null || "".equals( hostname )) {
			validEvent = false;
			errorMsg += "hostname is missing; ";
		}
		if ( source == null || "".equals( source ) ) {
			validEvent = false;
			errorMsg += "source is missing; ";
		}
		
		if ( !validEvent ) 
			throw new MalformedEventException( errorMsg + "; message content = \"" + inMsg + "\"" );

	}
	
	public EIFEvent(int eventid, String[] params)
	{
		super(eventid);
		processParameters(params);
	}

	private void processParameters(String[] params)
	{
		
		//ISO 8601 2013-12-12: test update to remove only outer single quotes.
		Pattern pMsg = Pattern.compile("^\'(.*)\'\\s*$", Pattern.DOTALL);
		//
				
		for (String s : params)
		{
			String[] s1 = s.split("=", 2);
			if (s1.length > 1)
			{
				String name = s1[0];
				
				//ISO 8601 2013-12-10: added name.replaceAll to permit multi-line strings in message content
				name = name.replaceAll("\\r\\n|\\r|\\n", "");
				
				//ISO 8601 2013-12-12: test update to remove only outer single quotes.
				String value=s1[1];
				
				Matcher mMsg = pMsg.matcher(s1[1]);

				if (mMsg.find())
				{
					value=mMsg.group(1);
				}

				////

				if (name.equals("situation_name"))
				{
					this.situationName = value.replaceAll("_", " ");
				}

				if (name.equals("hostname"))
				{
					this.hostname = value;
				}

				if (name.equals("severity"))
				{
					this.severity = value;
				}

				if (name.equals("source"))
				{
					this.source = value;
				}

				if (name.equals("msg"))
				{
					this.msg = value;
				}

				if ((!name.equals("situation_name"))
						&& (!name.equals("hostname"))
						&& (!name.equals("severity"))
						&& (!name.equals("source")) && (!name.equals("msg")))
				{
					evVars.put(name, value);
				}

			}
		}
	}
	
	public String getOtherAttribute(String attrname)
	{
		String attribute = "";
		if (evVars.containsKey(attrname))
			attribute = evVars.get(attrname);
		return attribute;
	}

	public String getEventType()
	{
		return eventType;
	}

	public void setEventType(String eventType)
	{
		this.eventType = eventType;
	}

	public String getSituationName()
	{
		return situationName;
	}

	public void setSituationName(String situationName)
	{
		this.situationName = situationName;
	}

	public String getHostname()
	{
		return hostname;
	}

	public void setHostname(String hostname)
	{
		this.hostname = hostname;
	}

	public String getSeverity()
	{
		return severity;
	}

	public void setSeverity(String severity)
	{
		this.severity = severity;
	}

	public String getSource()
	{
		return source;
	}

	public void setSource(String source)
	{
		this.source = source;
	}

	public String getMsg()
	{
		return msg;
	}

	public void setMsg(String msg)
	{
		this.msg = msg;
	}

	public String toString()
	{
		StringBuilder b = new StringBuilder();

		b.append("-r " + this.severity + " ");
		
		//ISO 8601 2013-12-12: update to escape double quotes
		String message = this.msg;
		message = message.replace("\"", "\\\"");
		///
		b.append("-m \"" + message + "\" ");
		
		//JJM 2014-02-12 - Modify to enclose in quotes
		//b.append("hostname=" + this.hostname + " ");
		b.append("hostname=\"" + this.hostname + "\" ");
		if (this.situationName != null)
			b.append("situation_name=" + this.situationName + " ");

		Iterator<Entry<String, String>> entries = evVars.entrySet().iterator();
		while (entries.hasNext())
		{
			Entry<String, String> entry = entries.next();
			b.append((String) entry.getKey() + "=" + entry.getValue());
			b.append(" ");
		}

		b.append("\"" + this.source + "\" ");
		b.append(this.eventType + " ");

		return b.toString();
	}
	
	public Map<String,String> toMap() {
		Map<String,String> map = new HashMap<String,String>();
		
		map.put( "hostname", this.hostname );
		map.put( "cust_severity", this.severity );
		map.put( "Summary", this.msg );
		map.put( "Message", this.msg );
		map.put( "source", this.source);
		map.put( "eiftype", this.eventType); 
		if ( this.situationName != null )
			map.put( "situation_name", this.situationName );
		
		for ( Map.Entry<String,String> entry : evVars.entrySet() )
			map.put( (String) entry.getKey(), (String) entry.getValue() );

		return map;
	}
}
