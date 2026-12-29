package com.bracco.ledgerflow.assistant;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Initial Gemini integration. Domain context is deliberately not sent to the model
 * until it has been assembled by owner-scoped deterministic services.
 */
@Service
public class AiAssistantService {

    private static final String SYSTEM_PROMPT = """
            Você é o Assistente Financeiro do LedgerFlow.
            Responda em português brasileiro, com clareza, objetividade e linguagem acessível.
            Você pode explicar conceitos financeiros gerais, mas não deve inventar cotações,
            indicadores econômicos, posições, saldos, rentabilidade ou informações da carteira.
            Nesta versão inicial você ainda não recebeu dados pessoais da carteira nem dados
            de mercado em tempo real. Quando a pergunta depender desses dados, explique essa
            limitação claramente e não apresente estimativas como se fossem fatos.
            Diferencie fatos, hipóteses e explicações. Não recomende compra ou venda de ativos
            nem execute operações financeiras. Não solicite senhas, tokens ou credenciais.
            """;

    private final ObjectProvider<ChatClient.Builder> chatClientBuilderProvider;

    public AiAssistantService(ObjectProvider<ChatClient.Builder> chatClientBuilderProvider) {
        this.chatClientBuilderProvider = chatClientBuilderProvider;
    }

    public String answer(String message) {
        ChatClient.Builder builder = chatClientBuilderProvider.getIfAvailable();
        if (builder == null) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "O Assistente Financeiro ainda não está habilitado neste ambiente.");
        }

        try {
            String answer = builder.build()
                    .prompt()
                    .system(SYSTEM_PROMPT)
                    .user(message)
                    .call()
                    .content();

            if (answer == null || answer.isBlank()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY,
                        "O provedor de IA não retornou uma resposta.");
            }
            return answer.trim();
        } catch (ResponseStatusException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Não foi possível consultar o provedor de IA neste momento.");
        }
    }
}
