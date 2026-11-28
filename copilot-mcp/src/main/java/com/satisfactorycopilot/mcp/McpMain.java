package com.satisfactorycopilot.mcp;

import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.server.McpSyncServer;
import io.modelcontextprotocol.server.transport.StdioServerTransportProvider;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.ServerCapabilities;
import io.modelcontextprotocol.spec.McpSchema.Tool;

import java.util.Map;

/**
 * Point d'entrée du serveur MCP en stdio (D-58, D-61). Spike du SDK (D-62) : un seul outil {@code ping}.
 * stdout est le canal du protocole : rien d'autre ne doit y écrire.
 */
public final class McpMain {

    private McpMain() {
    }

    public static void main(String[] args) throws InterruptedException {
        McpJsonMapper json = McpJsonDefaults.getMapper();
        Tool ping = Tool.builder()
                .name("ping")
                .description("Health check of the Satisfactory Copilot server. Returns pong.")
                .inputSchema(Map.of("type", "object", "properties", Map.of()))
                .build();
        SyncToolSpecification pingSpec = SyncToolSpecification.builder()
                .tool(ping)
                .callHandler((exchange, request) -> CallToolResult.builder().addTextContent("pong").build())
                .build();
        McpSyncServer server = McpServer.sync(new StdioServerTransportProvider(json))
                .serverInfo("satisfactory-copilot", "0.1.0-SNAPSHOT")
                .capabilities(ServerCapabilities.builder().tools(false).build())
                .tools(pingSpec)
                .build();
        // Le transport lit stdin sur ses propres threads : le processus vit jusqu'à la fermeture de stdin.
        Runtime.getRuntime().addShutdownHook(new Thread(server::closeGracefully));
        Thread.currentThread().join();
    }
}
