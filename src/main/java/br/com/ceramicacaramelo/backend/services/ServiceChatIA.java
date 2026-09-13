package br.com.ceramicacaramelo.backend.services;

import br.com.ceramicacaramelo.backend.domain.Peca;
import br.com.ceramicacaramelo.backend.dto.ChatMensagemDTO;
import br.com.ceramicacaramelo.backend.dto.ChatRequisicaoDTO;
import br.com.ceramicacaramelo.backend.dto.ChatRespostaDTO;
import br.com.ceramicacaramelo.backend.dto.PecaRecomendadaDTO;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class ServiceChatIA {

    @PersistenceContext
    private EntityManager em;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    public ChatRespostaDTO processarMensagem(ChatRequisicaoDTO requisicao) {
        String msgUsuario = requisicao.getMensagem() != null ? requisicao.getMensagem().trim() : "";
        if (msgUsuario.isEmpty()) {
            return new ChatRespostaDTO("Olá! Em que posso ajudar você a escolher a peça de cerâmica perfeita hoje?", Collections.emptyList());
        }

        // Buscar peças ativas no catálogo
        List<Peca> pecasDisponiveis = em.createQuery(
                "SELECT p FROM Peca p WHERE p.ativo = true ORDER BY p.id ASC", Peca.class)
                .getResultList();

        if (pecasDisponiveis.isEmpty()) {
            return new ChatRespostaDTO("Olá! Nosso ateliê está no momento sem peças disponíveis em estoque para pronta entrega. Volte em breve para novas coleções artesanais!", Collections.emptyList());
        }

        // Buscar histórico de compras passadas do cliente (se clienteId estiver presente)
        List<Peca> pecasCompradas = new ArrayList<>();
        if (requisicao.getClienteId() != null) {
            try {
                pecasCompradas = em.createQuery(
                        "SELECT DISTINCT ip.peca FROM ItemPedido ip WHERE ip.pedido.cliente.id = :cid AND ip.pedido.status <> 'CANCELADO'", Peca.class)
                        .setParameter("cid", requisicao.getClienteId())
                        .getResultList();
            } catch (Exception e) {
                System.err.println("Aviso: Não foi possível carregar histórico de compras do cliente: " + e.getMessage());
            }
        }

        String apiKey = System.getenv("OPENAI_API_KEY");
        if (apiKey != null && !apiKey.trim().isEmpty()) {
            try {
                ChatRespostaDTO respostaOpenAI = chamarOpenAI(apiKey, msgUsuario, requisicao.getHistorico(), pecasDisponiveis, pecasCompradas);
                if (respostaOpenAI != null) {
                    return respostaOpenAI;
                }
            } catch (Exception e) {
                System.err.println("Aviso: Falha ao consultar OpenAI, ativando fallback local inteligente: " + e.getMessage());
            }
        }

        // Fallback Inteligente baseado em NLP e regras semânticas (com suporte a compras passadas)
        return processarFallbackSemantico(msgUsuario, pecasDisponiveis, pecasCompradas);
    }

    private ChatRespostaDTO chamarOpenAI(String apiKey, String mensagem, List<ChatMensagemDTO> historico, List<Peca> catalogo, List<Peca> pecasCompradas) throws Exception {
        // Montar resumo do catálogo para o prompt
        StringBuilder catalogoPrompt = new StringBuilder();
        for (Peca p : catalogo) {
            catalogoPrompt.append(String.format(
                    "- ID %d: '%s' | Categoria: %s | Preço: R$ %.2f | Estoque: %d | Argila: %s | Esmalte: %s | Forno: %s | Microondas: %s\n",
                    p.getId(), p.getNome(), p.getCategoria(), p.getValorVenda(), p.getEstoque(),
                    p.getTipoArgila(), p.getTipoEsmalte(),
                    p.getVaiAoForno() ? "Sim" : "Não",
                    p.getVaiAoMicroondas() ? "Sim" : "Não"
            ));
        }

        StringBuilder historicoComprasPrompt = new StringBuilder();
        if (!pecasCompradas.isEmpty()) {
            historicoComprasPrompt.append("\nHistórico de Peças que este Cliente Já Comprou no nosso ateliê:\n");
            for (Peca p : pecasCompradas) {
                historicoComprasPrompt.append(String.format("- '%s' (Categoria: %s, Argila: %s, Esmalte: %s)\n",
                        p.getNome(), p.getCategoria(), p.getTipoArgila(), p.getTipoEsmalte()));
            }
            historicoComprasPrompt.append("\nInstrução Especial de Recomendação por Compras Passadas:\n" +
                    "Se o cliente perguntar o que combina com suas peças, ou pedir sugestões personalizadas para expandir sua mesa/coleção, " +
                    "sugira produtos complementares do catálogo que harmonizem em argila, acabamento ou função com o que ele já comprou " +
                    "(evite sugerir a exata mesma peça a não ser que faça sentido como jogo). " +
                    "Mencione com gentileza e carinho as peças que ele já tem em casa!\n");
        }

        String systemPrompt = "Você é o Caramelo Bot, consultor e especialista apaixonado por cerâmica artesanal brasileira da loja 'Caramelo Cerâmicas'.\n" +
                "Seu tom é caloroso, refinado, atencioso e prestativo.\n" +
                "Objetivo: Ajudar o cliente respondendo dúvidas e recomendando de 1 a 3 peças reais do nosso catálogo oficial que melhor atendem ao que ele procura.\n" +
                "Regras obrigatórias:\n" +
                "1. Fale sempre em Português do Brasil de forma empática e natural.\n" +
                "2. Ao recomendar peças, explique brevemente por que cada uma combina com o estilo, necessidade ou compras passadas do cliente.\n" +
                "3. Ao final da sua mensagem, inclua obrigatoriamente uma linha com os IDs recomendados no seguinte formato exato:\n" +
                "RECOMENDACOES_IDS:[id1, id2]\n" +
                "Exemplo: RECOMENDACOES_IDS:[1, 2]. Se for apenas um 'olá' ou dúvida genérica sem recomendação, coloque: RECOMENDACOES_IDS:[]\n\n" +
                "Catálogo de Peças Atuais:\n" + catalogoPrompt + "\n" + historicoComprasPrompt;

        List<Map<String, String>> messages = new ArrayList<>();
        messages.add(Map.of("role", "system", "content", systemPrompt));

        if (historico != null) {
            for (ChatMensagemDTO h : historico) {
                String role = "bot".equalsIgnoreCase(h.getRemetente()) ? "assistant" : "user";
                messages.add(Map.of("role", role, "content", h.getTexto()));
            }
        }
        messages.add(Map.of("role", "user", "content", mensagem));

        Map<String, Object> requestBodyMap = new HashMap<>();
        requestBodyMap.put("model", "gpt-4o-mini");
        requestBodyMap.put("messages", messages);
        requestBodyMap.put("temperature", 0.7);

        String jsonBody = objectMapper.writeValueAsString(requestBodyMap);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("https://api.openai.com/v1/chat/completions"))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + apiKey)
                .timeout(Duration.ofSeconds(15))
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

        if (response.statusCode() == 200) {
            JsonNode root = objectMapper.readTree(response.body());
            String conteudo = root.path("choices").get(0).path("message").path("content").asText();

            // Extrair IDs de recomendação
            List<Long> idsRecomendados = new ArrayList<>();
            Pattern pattern = Pattern.compile("RECOMENDACOES_IDS:\\s*\\[([^\\]]*)\\]");
            Matcher matcher = pattern.matcher(conteudo);

            String textoLimpo = conteudo;
            if (matcher.find()) {
                String idsStr = matcher.group(1).trim();
                if (!idsStr.isEmpty()) {
                    String[] partes = idsStr.split(",");
                    for (String p : partes) {
                        try {
                            idsRecomendados.add(Long.parseLong(p.trim()));
                        } catch (NumberFormatException ignored) {}
                    }
                }
                textoLimpo = matcher.replaceAll("").trim();
            }

            // Buscar peças recomendadas
            List<PecaRecomendadaDTO> pecasDTO = catalogo.stream()
                    .filter(p -> idsRecomendados.contains(p.getId()))
                    .map(this::converterParaDTO)
                    .collect(Collectors.toList());

            return new ChatRespostaDTO(textoLimpo, pecasDTO);
        }

        return null;
    }

    private ChatRespostaDTO processarFallbackSemantico(String mensagem, List<Peca> catalogo, List<Peca> pecasCompradas) {
        String msgLower = mensagem.toLowerCase();

        // 1. Caso o cliente peça algo baseado nas compras passadas
        boolean querCombinacaoPassada = msgLower.contains("compr") || msgLower.contains("passad") ||
                msgLower.contains("combina com") || msgLower.contains("colecao") || msgLower.contains("coleção") ||
                msgLower.contains("anterior") || msgLower.contains("ja tenho") || msgLower.contains("já tenho");

        if (querCombinacaoPassada && !pecasCompradas.isEmpty()) {
            Set<Long> idsComprados = pecasCompradas.stream().map(Peca::getId).collect(Collectors.toSet());
            Set<String> argilasCompradas = pecasCompradas.stream()
                    .map(p -> p.getTipoArgila() != null ? p.getTipoArgila().toLowerCase() : "")
                    .collect(Collectors.toSet());

            // Buscar peças do catálogo que harmonizem (mesma argila ou categorias diferentes)
            List<Peca> complementares = catalogo.stream()
                    .filter(p -> !idsComprados.contains(p.getId()))
                    .filter(p -> {
                        String argila = p.getTipoArgila() != null ? p.getTipoArgila().toLowerCase() : "";
                        return argilasCompradas.contains(argila);
                    })
                    .limit(3)
                    .collect(Collectors.toList());

            if (complementares.isEmpty()) {
                complementares = catalogo.stream()
                        .filter(p -> !idsComprados.contains(p.getId()))
                        .limit(2)
                        .collect(Collectors.toList());
            }

            String nomesPassados = pecasCompradas.stream().map(Peca::getNome).collect(Collectors.joining(", "));
            StringBuilder resp = new StringBuilder();
            resp.append(String.format("Que ótimo rever você por aqui! Vi no seu histórico que você já possui a peça **%s** da nossa coleção.\n\n", nomesPassados));
            resp.append("Para harmonizar perfeitamente com o estilo e os tons das peças que você já tem em casa, separei estas sugestões complementares:\n\n");

            for (Peca p : complementares) {
                resp.append(String.format("• **%s** (%s): Modelada em %s, criando uma combinação sofisticada e acolhedora na mesa posta.\n",
                        p.getNome(), p.getCategoria(), p.getTipoArgila()));
            }
            resp.append("\nVeja os detalhes das peças logo abaixo:");

            List<PecaRecomendadaDTO> dtos = complementares.stream()
                    .map(this::converterParaDTO)
                    .collect(Collectors.toList());

            return new ChatRespostaDTO(resp.toString(), dtos);
        }

        // 2. Busca por afinidade semântica geral
        List<Peca> selecionadas = catalogo.stream()
                .filter(p -> {
                    String nome = (p.getNome() != null ? p.getNome() : "").toLowerCase();
                    String cat = (p.getCategoria() != null ? p.getCategoria() : "").toLowerCase();
                    String argila = (p.getTipoArgila() != null ? p.getTipoArgila() : "").toLowerCase();

                    if (msgLower.contains(cat) || msgLower.contains(nome)) return true;

                    // Sinonímias comuns de cerâmica e utilidades
                    if ((msgLower.contains("café") || msgLower.contains("cafe") || msgLower.contains("chá") || msgLower.contains("cha")) &&
                            (cat.contains("xícara") || cat.contains("xicara") || cat.contains("caneca") || nome.contains("caneca") || nome.contains("xícara"))) {
                        return true;
                    }
                    if ((msgLower.contains("sopa") || msgLower.contains("caldo") || msgLower.contains("cereal") || msgLower.contains("açaí") || msgLower.contains("acai") || msgLower.contains("fruta")) &&
                            (cat.contains("bowl") || nome.contains("bowl") || cat.contains("tigela") || nome.contains("tigela"))) {
                        return true;
                    }
                    if ((msgLower.contains("almoço") || msgLower.contains("jantar") || msgLower.contains("refeição") || msgLower.contains("servir")) &&
                            (cat.contains("prato") || nome.contains("prato") || cat.contains("travessa"))) {
                        return true;
                    }
                    if ((msgLower.contains("flor") || msgLower.contains("flores") || msgLower.contains("planta") || msgLower.contains("decor")) &&
                            (cat.contains("vaso") || nome.contains("vaso") || cat.contains("cachepô"))) {
                        return true;
                    }
                    if ((msgLower.contains("rústic") || msgLower.contains("rustic") || msgLower.contains("natural") || msgLower.contains("artesanal")) &&
                            (argila.contains("terracota") || argila.contains("shino") || nome.contains("rústic") || nome.contains("rustic"))) {
                        return true;
                    }
                    if (msgLower.contains("presente") || msgLower.contains("presentear") || msgLower.contains("especial")) {
                        return true;
                    }
                    return false;
                })
                .limit(3)
                .collect(Collectors.toList());

        // Se não houver termos específicos, pega até 2 peças para apresentar o ateliê
        if (selecionadas.isEmpty()) {
            selecionadas = catalogo.stream().limit(2).collect(Collectors.toList());
        }

        StringBuilder resposta = new StringBuilder();
        if (msgLower.contains("olá") || msgLower.contains("ola") || msgLower.contains("bom dia") || msgLower.contains("boa tarde") || msgLower.contains("boa noite")) {
            resposta.append("Olá! Que alegria ter você aqui no ateliê da Caramelo Cerâmicas! ");
        }

        if (!selecionadas.isEmpty()) {
            resposta.append("Com base no que você busca, separei peças especiais feitas à mão que trazem elegância, afeto e funcionalidade para o seu ambiente:\n\n");
            for (Peca p : selecionadas) {
                resposta.append(String.format("• **%s** (%s): Modelada em %s, ideal tanto para o dia a dia quanto para compor a mesa com muito charme.\n",
                        p.getNome(), p.getCategoria(), p.getTipoArgila()));
            }
            resposta.append("\nVocê pode conferir os detalhes logo abaixo!");
        } else {
            resposta.append("Temos várias coleções artesanais únicas prontas para encantar seu lar. Como posso te orientar na escolha ideal?");
        }

        List<PecaRecomendadaDTO> dtos = selecionadas.stream()
                .map(this::converterParaDTO)
                .collect(Collectors.toList());

        return new ChatRespostaDTO(resposta.toString(), dtos);
    }

    private PecaRecomendadaDTO converterParaDTO(Peca p) {
        return new PecaRecomendadaDTO(
                p.getId(),
                p.getNome(),
                p.getCategoria(),
                p.getValorVenda(),
                p.getImagemUrl(),
                p.getTipoArgila(),
                p.getTipoEsmalte(),
                p.getEstoque()
        );
    }
}