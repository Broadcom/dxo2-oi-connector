package com.ca.integration.eif;

import java.io.IOException;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

import org.acplt.oncrpc.*;
import org.acplt.oncrpc.apps.jportmap.OncRpcEmbeddedPortmap;
import org.apache.commons.cli.*;
import org.apache.log4j.Logger;

import com.ca.integration.eif.nio.MessageWorker;
import com.ca.integration.eif.nio.NioServer;
import com.ca.field.connector.*;

/*
 * Performs all of the startup tasks for the EIF Listener
 */
public class EIFListener extends Thread
{
	BlockingQueue<SourceEvent> evQueue = new LinkedBlockingQueue<SourceEvent>();
	private int port = 5529;
	private String command = null;
	private String dest = null;
	private Logger log = Logger.getLogger(getClass());
	private IMdrProcessor processor;  
	private boolean shutdownFlag = false;
	
	public OncRpcEmbeddedPortmap epm;

	private static int heartbeatid = -69632;

	private static int tecprogram = 100033057;
	private static int tecversion = 1;

	public void RegisterPortmap() throws IOException, OncRpcException,
			UnknownHostException
	{
		//
		// Diagnostic: Is a portmapper already running?
		//
		boolean externalPortmap = OncRpcEmbeddedPortmap.isPortmapRunning();
		if (externalPortmap)
		{
			log.warn("Checking for portmap service: A portmap service is already running.");
		}
		else
		{
			log.warn("Checking for portmap service: No portmap service available.");

			//
			// Create embedded portmap service and check whether is has sprung
			// into action.
			//
			log.warn("Creating embedded portmap instance.");
			try
			{
				epm = new OncRpcEmbeddedPortmap();
			}
			catch (IOException e)
			{
				log.error("ERROR: Embedded portmap failed:", e);
			}
			catch (OncRpcException e)
			{
				log.error("ERROR: Embedded portmap failed:,e");
			}

			if (!epm.embeddedPortmapInUse())
			{
				log.warn("Portmap embedded service not used.");
			}
			else
			{
				log.warn("Portmap embedded service started.");
			}
			if (epm.embeddedPortmapInUse() == externalPortmap)
			{
				log.error("ERROR: no portmap service available.");
				return;
			}
			log.warn("Portmap passed.");
		}

		//
		// Now register EIF ONC/RPC program. Note that the embedded
		// portmap service must not automatically spin down when deregistering
		// the non-existing dummy program.
		//
		OncRpcPortmapClient pmap = new OncRpcPortmapClient(
				InetAddress.getByName("127.0.0.1"));

		log.info("Registering EIF Listener");
		if (!pmap.setPort(tecprogram, tecversion, OncRpcProtocols.ONCRPC_TCP,
				this.port))
			log.error("Could not register EIF Listener with portmapper");

		/*
		Runtime.getRuntime().addShutdownHook(new Thread()
		{
			public void run()
			{
				log.info("Deregistering EIF Listener");
				OncRpcPortmapClient pmap;
				try
				{
					pmap = new OncRpcPortmapClient(InetAddress
							.getByName("127.0.0.1"));
					pmap.unsetPort(tecprogram, tecversion);
				}
				catch (IOException e)
				{
					e.printStackTrace();
				}
				catch (OncRpcException e)
				{
					e.printStackTrace();
				}

			}
		});
		*/
		log.info( "Registration complete" );
	}
	
	public boolean initialize( IMdrProcessor _proc, int _port ) {

		boolean retval = false;
		this.processor = _proc;
		this.port = _port;
		
		Thread hbThread = new Thread(null, new Heartbeat(this.evQueue,
				EIFListener.heartbeatid), "Heartbeat");
		hbThread.start();

		while ( true ) {
			try
			{
				MessageWorker worker = new MessageWorker(this.evQueue);
				new Thread(null, worker, "MessageWorker").start();
				new Thread(null, new NioServer(null, port, worker, log),
						"NIOServer").start();
			}
			catch (IOException e)
			{
				if (e.getClass()==BindException.class)
				{
					log.error("EIFListener : Unable to bind to socket " + this.port +
							  ".  Make sure no other instances of the listener are running." );
				}
				else
					log.error("IOException starting EIF Listener", e);
				
				break;
			}
			
			try
			{
				RegisterPortmap();
				retval = true;
				break;
			}
			catch (IOException e)
			{
				log.error("EIFListener Init Failure", e);
			}
			catch (OncRpcException e)
			{
				log.error("EIFListener Init Failure", e);
			}
			
			break;
		} while (true)

		return retval;
	}

	public void run()
	{
		while ( !shutdownFlag )
		{
			processQueue();
		}
	}

	public void shutdown() {
		shutdownFlag = true;
	}
	
	private void processQueue()
	{
		try
		{
			SourceEvent ev = (SourceEvent) this.evQueue.take();

			if (ev.getEventId() == EIFListener.heartbeatid)
			{
				log.info(ev);
				return;
			}
			else
			{
				log.debug("Creating event");
				log.debug(ev.getEventId() + ":" + ev);
			}

			Map<String,String> map = ((EIFEvent) ev).toMap();
			map.put( "casource", "eif" );
			((ICIProcessor) processor).postAlert( map, false, false, null );
			
			/*
			String output = "\"" + command + "\" -S " + dest + " "
					+ ev.toString();
			String[] processCommand = { "cmd", "/c", output };
			log.info(output);

			Runtime rt = Runtime.getRuntime();
			//The code still isn't really correct because you can get the 
			//"ExitValue: " printout before the stream gobblers have returned. You have to have a 'finished' boolean flag in the stream gobblers 
			//which the outside calling code checks to see when the gobblers have really printed their final characters.
			Process proc = rt.exec(processCommand);

			StreamGobbler errorGobbler = new StreamGobbler(
					proc.getErrorStream(), "ERROR");

			// any output?
			StreamGobbler outputGobbler = new StreamGobbler(
					proc.getInputStream(), "OUTPUT");

			// kick them off
			outputGobbler.start();
			errorGobbler.start();

			try
			{
				// any error???
				int exitVal = proc.waitFor();
				log.warn("ExitValue: " + exitVal);
			}
			catch (IllegalThreadStateException e)
			{
				log.warn("Timeout - destroying process");
				proc.destroy();
			}
			outputGobbler.join(0); // Wait for the process to terminate, otherwise move on...
			errorGobbler.join(0); // Wait for the process to terminate, otherwise move on...
			*/
		}
		catch (InvalidDataException ex )
		{
			log.error( "Invalid data map passed to postAlert from EIFListener", ex );
		}
		catch (InterruptedException localInterruptedException)
		{
			log.error("EIFListener Failure", localInterruptedException);
		}
		/*
		catch (IOException e)
		{
			log.error("EIFListener Failure", e);
		}
		*/
	}
	
	void postEIFEvent( EIFEvent ev ) {
		
		Map<String,String> map = new HashMap<String,String>();
		
		map.put( "hostname", ev.getHostname() );
		map.put( "cust_severity", ev.getSeverity() );
		map.put( "Summary", ev.getMsg() );
		map.put( "Message", ev.getMsg() );
		
	}

	/*
	void parseCommandLine(String[] args) throws MissingOptionException,
			ParseException
	{
		Options opts = new Options();

		OptionBuilder.withArgName("port");
		OptionBuilder.hasArg();
		OptionBuilder.isRequired();
		OptionBuilder.withDescription("TCP port to listen for event messages");
		Option port = OptionBuilder.create("port");

		// Temporary use of postemsg script while converting.
		OptionBuilder.withArgName("postemsg");
		OptionBuilder.hasArg();
		OptionBuilder.isRequired();
		OptionBuilder.withDescription("Command line to execute postemsg");
		Option postemsg = OptionBuilder.create("postemsg");

		// Temporary use of postemsg script while converting.
		OptionBuilder.withArgName("dest");
		OptionBuilder.hasArg();
		OptionBuilder.isRequired();
		OptionBuilder.withDescription("Destination server");
		Option dest = OptionBuilder.create("dest");

		opts.addOption(port);

		// remove this to disable the postemsg option
		opts.addOption(postemsg);
		opts.addOption(dest);

		Parser cliParser = new PosixParser();
		CommandLine line = null;
		try
		{
			line = cliParser.parse(opts, args);
			if (line.hasOption("port"))
				this.port = Integer.parseInt(line.getOptionValue("port"));
			if (line.hasOption("postemsg"))
				this.command = line.getOptionValue("postemsg");
			if (line.hasOption("dest"))
				this.dest = line.getOptionValue("dest");
		}
		catch (MissingOptionException e)
		{
			System.err.println(e.getMessage());
			HelpFormatter formatter = new HelpFormatter();
			formatter.printHelp("EIFlistener", opts);
			throw e;
		}
		catch (ParseException e)
		{
			e.getMessage();
			throw e;
		}
	}
	*/

	public static void main(String[] args) throws ParseException
	{
		EIFListener processor = new EIFListener();
		/*
		try
		{
			processor.parseCommandLine(args);
		}
		catch (MissingOptionException e)
		{
			System.exit(2);
		}
		*/

		processor.start();
	}
}
