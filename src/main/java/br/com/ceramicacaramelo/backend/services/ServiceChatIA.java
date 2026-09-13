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

        String apiKey = System.getenv("OPENAI_API_KEY");
        if (apiKey != null && !apiKey.trim().isEmpty()) {
            try {
                ChatRespostaDTO respostaOpenAI = chamarOpenAI(apiKey, msgUsuario, requisicao.getHistorico(), pecasDisponiveis);
                if (respostaOpenAI != null) {
                    return respostaOpenAI;
                }
            } catch (Exception e) {
                System.err.println("Aviso: Falha ao consultar OpenAI, ativando fallback local inteligente: " + e.getMessage());
            }
        }

        // Fallback Inteligente baseado em NLP e regras semânticas
        return processarFallbackSemantico(msgUsuario, pecasDisponiveis);
    }

    private ChatRespostaDTO chamarOpenAI(String apiKey, String mensagem, List<ChatMensagemDTO> historico, List<Peca> catalogo) throws Exception {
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

        String systemPrompt = "Você é o Caramelo Bot, consultor e especialista apaixonado por cerâmica artesanal brasileira da loja 'Caramelo Cerâmicas'.\n" +
                "Seu tom é caloroso, refinado, atencioso e prestativo.\n" +
                "Objetivo: Ajudar o cliente respondendo dúvidas e recomendando de 1 a 3 peças reais do nosso catálogo oficial que melhor atendem ao que ele procura.\n" +
                "Regras obrigatórias:\n" +
                "1. Fale sempre em Português do Brasil de forma empática e natural.\n" +
                "2. Ao recomendar peças, explique brevemente por que cada uma combina com o estilo ou necessidade do cliente.\n" +
                "3. Ao final da sua mensagem, inclua obrigatoriamente uma linha com os IDs recomendados no seguinte formato exato:\n" +
                "RECOMENDACOES_IDS:[id1, id2]\n" +
                "Exemplo: RECOMENDACOES_IDS:[1, 2]. Se for apenas um 'olá' ou dúvida genérica sem recomendação, coloque: RECOMENDACOES_IDS:[]\n\n" +
                "Catálogo de Peças Atuais:\n" + catalogoPrompt;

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

    private ChatRespostaDTO processarFallbackSemantico(String mensagem, List<Peca> catalogo) {
        String msgLower = mensagem.toLowerCase();

        // Mapeamento de termos para encontrar produtos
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
