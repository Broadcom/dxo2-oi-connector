package com.ca.integration.eif.nio;

import java.io.*;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.channels.spi.SelectorProvider;
import java.nio.charset.Charset;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.log4j.Logger;

//import com.ca.integration.eif.EIFListener;

public class NioServer implements Runnable
{
	// The host:port combination to listen on
	private InetAddress hostAddress;
	private int port;

	// The channel on which we'll accept connections
	private ServerSocketChannel serverChannel;

	// The selector we'll be monitoring
	private Selector selector;
	
	// Logger
	private Logger log;

	// The buffer into which we'll read data when it's available
	private ByteBuffer readBuffer = ByteBuffer.allocate(8192);

	private MessageWorker worker;

	// A list of PendingChange instances
	private List<ChangeRequest> pendingChanges = new LinkedList<ChangeRequest>();

	// Maps a SocketChannel to a list of ByteBuffer instances
	private Map<SocketChannel, List<ByteBuffer>> pendingData = new HashMap<SocketChannel, List<ByteBuffer>>();

	//Holds leftover buffer text that does not complete our pattern.
	private HashMap<SocketChannel, String> deferredtext = new HashMap<SocketChannel, String>();

	//text pattern we will look for to know if we have an EIF message
	Pattern pMsg = Pattern.compile("<START>>.{29}(.*?)END[\\s\\r\\n]*\\cA", Pattern.DOTALL);
	
	//Capture file for all input
	BufferedOutputStream capStream;
	
	
	public NioServer(InetAddress hostAddress, int port, MessageWorker worker, Logger log)
			throws IOException
	{
		this.hostAddress = hostAddress;
		this.port = port;
		this.selector = this.initSelector();
		this.worker = worker;
		this.log = log;
		
	}

	public void send(SocketChannel socket, byte[] data)
	{
		synchronized (this.pendingChanges)
		{
			// Indicate we want the interest ops set changed
			this.pendingChanges.add(new ChangeRequest(socket,
					ChangeRequest.CHANGEOPS, SelectionKey.OP_WRITE));

			// And queue the data we want written
			synchronized (this.pendingData)
			{
				List<ByteBuffer> queue = this.pendingData.get(socket);
				if (queue == null)
				{
					queue = new ArrayList<ByteBuffer>();
					this.pendingData.put(socket, queue);
				}
				queue.add(ByteBuffer.wrap(data));
			}
		}

		// Finally, wake up our selecting thread so it can make the required changes
		this.selector.wakeup();
	}

	public void run()
	{
		
		//JJM - Add Capture Log
		capStream = null;
		try { 
			capStream = new BufferedOutputStream( new FileOutputStream( new File( "EIFCapture.dat" ), true), 8192);
			capStream.write( (new Date() + " - Starting Capture Log \n\n").getBytes());
		}
		catch ( Exception ex ) {
			log.error( "Unable to open capture log" );
		}
			
		while (true)
		{
			try
			{
				// Process any pending changes
				synchronized (this.pendingChanges)
				{
					Iterator<ChangeRequest> changes = this.pendingChanges
							.iterator();
					while (changes.hasNext())
					{
						ChangeRequest change = changes.next();
						switch (change.type)
						{
							case ChangeRequest.CHANGEOPS:
								SelectionKey key = change.socket
										.keyFor(this.selector);
								key.interestOps(change.ops);
						}
					}
					this.pendingChanges.clear();
				}

				// Wait for an event one of the registered channels
				this.selector.select();

				// Iterate over the set of keys for which events are available
				Iterator<SelectionKey> selectedKeys = this.selector
						.selectedKeys().iterator();
				while (selectedKeys.hasNext())
				{
					SelectionKey key = (SelectionKey) selectedKeys.next();
					selectedKeys.remove();

					if (!key.isValid())
					{
						continue;
					}

					// Check what event is available and deal with it
					if (key.isAcceptable())
					{
						this.accept(key);
					}
					else
						if (key.isReadable())
						{
							this.read(key);
						}
						else
							if (key.isWritable())
							{
								this.write(key);
							}
				}
			}
			catch (Exception e)
			{
				e.printStackTrace();
			}
		}
	}

	private void accept(SelectionKey key) throws IOException
	{
		// For an accept to be pending the channel must be a server socket channel.
		ServerSocketChannel serverSocketChannel = (ServerSocketChannel) key
				.channel();

		// Accept the connection and make it non-blocking
		SocketChannel socketChannel = serverSocketChannel.accept();
		//Socket socket = socketChannel.socket();
		socketChannel.configureBlocking(false);

		// Register the new SocketChannel with our Selector, indicating
		// we'd like to be notified when there's data waiting to be read
		socketChannel.register(this.selector, SelectionKey.OP_READ);
	}

	private void read(SelectionKey key) throws IOException
	{
		SocketChannel socketChannel = (SocketChannel) key.channel();

		// Clear out our read buffer so it's ready for new data
		this.readBuffer.clear();

		// Attempt to read off the channel
		int numRead;
		try
		{
			numRead = socketChannel.read(this.readBuffer);
		}
		catch (IOException e)
		{
			// The remote forcibly closed the connection, cancel
			// the selection key and close the channel.
			if (deferredtext.containsKey(socketChannel))
				deferredtext.remove(socketChannel);
			key.cancel();
			socketChannel.close();
			return;
		}

		if (numRead == -1)
		{
			// Remote entity shut the socket down cleanly. Do the
			// same from our end and cancel the channel.
			if (deferredtext.containsKey(socketChannel))
				deferredtext.remove(socketChannel);
			key.channel().close();
			key.cancel();
			return;
		}

		readBuffer.flip();

		log.debug( "Bytes read from buffer :" + numRead );
		String str = Charset.forName("UTF-8").decode(readBuffer).toString();
		log.debug( "String length (1): " + str.length());
		
		//ISO 8601 2013-12-10: comment out to permit multi-line strings in message content... cannot do until Perl command is removed
		str = str.replaceAll("\\r\\n|\\r|\\n", "");
		log.debug( "String length(2): " + str.length());
		
		if (deferredtext.containsKey(socketChannel))
		{
			str = deferredtext.get(socketChannel).concat(str);
			log.debug( "String length after append deferred: " + str.length());
			deferredtext.remove(socketChannel);
		}
		log.debug( "Captured String \"" + str + "\"" );
		Matcher mMsg = pMsg.matcher(str);

		int last = 0;
		while (mMsg.find())
		{
			log.debug( "Message matched - processing data " );
			this.worker.processData(this, socketChannel, mMsg.group(1));
			last = mMsg.end();
			log.debug( "Buffer pos = " + last );
		}

		//remainder of buffer doesn't match our pattern.
		//save it until the next time we can read from the buffer
		String todefer = str.substring(last);
		if (!("".equals(todefer)))
		{
			log.debug( "End of message not found.. Deferring text. Buffer size = " + todefer.length() );
			deferredtext.put(socketChannel, todefer);
		}
		
		//JJM Log all inbound data to capture log
		readBuffer.rewind();
		byte[] data = new byte[8192];
		int bufSize = readBuffer.remaining();
		readBuffer.get( data, 0, bufSize );
		log.debug( bufSize + " bytes captured from buffer" );
		try {
			capStream.write( data, 0, bufSize );
			capStream.flush();
		}
		catch (IOException ex) {
			log.error( "Error writing data to capture log" );
		}
		
	}

	public static int byteArrayToInt(byte[] b)
	{
		return b[3] & 0xFF | (b[2] & 0xFF) << 8 | (b[1] & 0xFF) << 16
				| (b[0] & 0xFF) << 24;
	}

	private void write(SelectionKey key) throws IOException
	{
		SocketChannel socketChannel = (SocketChannel) key.channel();

		synchronized (this.pendingData)
		{
			List<ByteBuffer> queue = this.pendingData.get(socketChannel);

			// Write until there's not more data ...
			while (!queue.isEmpty())
			{
				ByteBuffer buf = (ByteBuffer) queue.get(0);
				socketChannel.write(buf);
				if (buf.remaining() > 0)
				{
					// ... or the socket's buffer fills up
					break;
				}
				queue.remove(0);
			}

			if (queue.isEmpty())
			{
				// We wrote away all data, so we're no longer interested
				// in writing on this socket. Switch back to waiting for
				// data.
				key.interestOps(SelectionKey.OP_READ);
			}
		}
	}

	private Selector initSelector() throws IOException
	{
		// Create a new selector
		Selector socketSelector = SelectorProvider.provider().openSelector();

		// Create a new non-blocking server socket channel
		this.serverChannel = ServerSocketChannel.open();
		serverChannel.configureBlocking(false);

		// Bind the server socket to the specified address and port
		InetSocketAddress isa = new InetSocketAddress(this.hostAddress,
				this.port);
		serverChannel.socket().bind(isa);

		// Register the server socket channel, indicating an interest in 
		// accepting new connections
		serverChannel.register(socketSelector, SelectionKey.OP_ACCEPT);

		return socketSelector;
	}

}