package com.ca.integration.eif.nio;

import java.nio.channels.SocketChannel;

class ServerDataEvent
{
	public NioServer server;
	public SocketChannel socket;
	public String data;

	public ServerDataEvent(NioServer server, SocketChannel socket, String data)
	{
		this.server = server;
		this.socket = socket;
		this.data = data;
	}
}