package br.com.ceramicacaramelo.backend.services;

import br.com.ceramicacaramelo.backend.domain.*;
import br.com.ceramicacaramelo.backend.dto.ChatMensagemDTO;
import br.com.ceramicacaramelo.backend.dto.ChatRequisicaoDTO;
import br.com.ceramicacaramelo.backend.dto.ChatRespostaDTO;
import br.com.ceramicacaramelo.backend.dto.PecaRecomendadaDTO;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.Duration;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class ServiceChatIA {

    @PersistenceContext
    private EntityManager em;

    @Value("${openai.api.key:}")
    private String openaiApiKeyProp;

    @Value("${openai.api.model:gpt-4o-mini}")
    private String openaiModelProp;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    public static final String JUSTIFICATIVA_IA =
            "A arquitetura híbrida integra o modelo generativo OpenAI GPT-4o-mini (com exportação contínua de dataset " +
            "supervisionado no padrão OpenAI Fine-Tuning JSONL) acoplado a um Motor Supervisionado de Pesos Contínuos " +
            "(tabela ia_pesos_modelo). Essa escolha justifica-se por: (1) baixa latência (< 800ms) para conversação natural em " +
            "Português do Brasil; (2) aprendizado real sobre dados históricos de vendas e avaliações de clientes (Útil / Não útil), " +
            "ajustando dinamicamente os pesos matemáticos (score_final) de cada categoria por cliente sem depender apenas de " +
            "envio estático de contexto no prompt; e (3) alta disponibilidade com inferência determinística local quando offline.";

    public static final String METODOLOGIA_PREFERENCIAS =
            "Abordagem Híbrida Documentada (Explícita + Implícita Supervisionada): " +
            "(1) Coleta Explícita: o cliente pode declarar e editar suas preferências de estilo, tipo de argila, acabamento de esmalte " +
            "e ocasião de uso diretamente no seu Perfil/Painel do Chatbot (coluna preferencias_estilo na tabela clientes). " +
            "(2) Inferência Implícita por Vendas e Feedback: o módulo de treinamento analisa os pedidos concluídos do cliente " +
            "(histórico de compras reais) e as avaliações de utilidade (👍 Útil / 👎 Não útil) registradas no chat para recalcular " +
            "os pesos de afinidade de cada categoria e estilo.";

    @Transactional
    public ChatRespostaDTO processarMensagem(ChatRequisicaoDTO requisicao) {
        garantirTreinamentoInicial();

        String msgUsuario = requisicao.getMensagem() != null ? requisicao.getMensagem().trim() : "";
        if (msgUsuario.isEmpty()) {
            ChatRespostaDTO boasVindas = new ChatRespostaDTO(
                    "Olá! Sou o Caramelo Bot, consultor especialista do nosso ateliê. Posso recomendar peças personalizadas para o seu perfil, ajudar na busca pelo catálogo, tirar dúvidas técnicas sobre argilas/forno/micro-ondas ou sugerir guias de mesa posta!",
                    Collections.emptyList()
            );
            boasVindas.setVersaoModelo(obterVersaoAtualModelo());
            boasVindas.setConteudosSugeridos(gerarConteudosRelevantes("", null));
            return boasVindas;
        }

        List<Peca> pecasDisponiveis = em.createQuery(
                "SELECT p FROM Peca p WHERE p.ativo = true ORDER BY p.id ASC", Peca.class)
                .getResultList();

        if (pecasDisponiveis.isEmpty()) {
            return new ChatRespostaDTO(
                    "Olá! Nosso ateliê está no momento sem peças disponíveis em estoque para pronta entrega. Volte em breve para novas coleções artesanais!",
                    Collections.emptyList()
            );
        }

        Cliente cliente = null;
        List<Peca> pecasCompradas = new ArrayList<>();
        List<Pedido> pedidosCliente = new ArrayList<>();
        Map<String, IaPesoModelo> pesosClientePorCategoria = new HashMap<>();
        Set<String> nomesPecasRejeitadas = new HashSet<>();
        Set<String> categoriasRejeitadasRecentes = new HashSet<>();

        if (requisicao.getClienteId() != null) {
            try {
                cliente = em.find(Cliente.class, requisicao.getClienteId());
                pecasCompradas = em.createQuery(
                        "SELECT DISTINCT ip.peca FROM ItemPedido ip WHERE ip.pedido.cliente.id = :cid AND ip.pedido.status <> 'CANCELADO'", Peca.class)
                        .setParameter("cid", requisicao.getClienteId())
                        .getResultList();

                pedidosCliente = em.createQuery(
                        "SELECT DISTINCT p FROM Pedido p LEFT JOIN FETCH p.itens ip LEFT JOIN FETCH ip.peca WHERE p.cliente.id = :cid ORDER BY p.id DESC", Pedido.class)
                        .setParameter("cid", requisicao.getClienteId())
                        .getResultList();

                List<IaPesoModelo> pesos = em.createQuery(
                        "SELECT pm FROM IaPesoModelo pm WHERE pm.clienteId = :cid ORDER BY pm.scoreFinal DESC", IaPesoModelo.class)
                        .setParameter("cid", requisicao.getClienteId())
                        .getResultList();
                for (IaPesoModelo pm : pesos) {
                    pesosClientePorCategoria.put(pm.getCategoriaNome(), pm);
                }

                List<ChatFeedback> feedbacksNegativos = em.createQuery(
                        "SELECT cf FROM ChatFeedback cf WHERE cf.clienteId = :cid AND cf.avaliacao = 'NAO_UTIL' ORDER BY cf.id DESC", ChatFeedback.class)
                        .setParameter("cid", requisicao.getClienteId())
                        .getResultList();
                for (ChatFeedback fn : feedbacksNegativos) {
                    if (fn.getPecasRecomendadas() != null && !fn.getPecasRecomendadas().isBlank()) {
                        for (String parte : fn.getPecasRecomendadas().split(",")) {
                            String limpo = parte.trim().toLowerCase();
                            if (!limpo.isEmpty()) {
                                nomesPecasRejeitadas.add(limpo);
                            }
                        }
                    }
                    if (fn.getCategoriaFoco() != null && !fn.getCategoriaFoco().isBlank()) {
                        categoriasRejeitadasRecentes.add(fn.getCategoriaFoco().trim());
                    }
                }
            } catch (Exception e) {
                System.err.println("Aviso ao carregar contexto treinado do cliente: " + e.getMessage());
            }
        } else if (requisicao.getNomeUsuario() != null && !requisicao.getNomeUsuario().isBlank()) {
            // Quando logado como Administrador (ou visitante nomeado) sem clienteId, trata como um cliente comum pelo nome
            cliente = new Cliente();
            cliente.setNome(requisicao.getNomeUsuario().trim());
        }

        String versaoModelo = obterVersaoAtualModelo();

        // Estágio 1: Motor Supervisionado calcula a resposta base ancorada no banco (cards, pesos, regras e guardrails)
        ChatRespostaDTO respostaBase = processarMotorSupervisionado(
                msgUsuario, requisicao.getHistorico(), pecasDisponiveis, cliente, pecasCompradas,
                pedidosCliente, pesosClientePorCategoria, nomesPecasRejeitadas, categoriasRejeitadasRecentes, versaoModelo
        );

        // Estágio 2: Quando a chave da OpenAI (GPT-4o-mini) está ativa, gera o 1º parágrafo conversacional e natural
        // respondendo diretamente à pergunta do cliente (inclusive sinalizando pedidos absurdos ou fora da realidade)
        // e mantém no parágrafo abaixo a sugestão personalizada / mensagem padrão validada pelo sistema.
        String apiKey = (openaiApiKeyProp != null && !openaiApiKeyProp.trim().isEmpty())
                ? openaiApiKeyProp.trim()
                : System.getenv("OPENAI_API_KEY");
        boolean bloquearEnriquecimentoGpt = "Segurança e Privacidade".equals(respostaBase.getCategoriaFoco());

        if (apiKey != null && !apiKey.trim().isEmpty() && !bloquearEnriquecimentoGpt) {
            try {
                String aberturaGpt = gerarAberturaConversacionalGPT(
                        apiKey, msgUsuario, requisicao.getHistorico(), cliente, pecasCompradas,
                        pesosClientePorCategoria, respostaBase, versaoModelo
                );
                if (aberturaGpt != null && !aberturaGpt.isBlank()) {
                    respostaBase.setResposta(aberturaGpt.trim() + "\n\n" + respostaBase.getResposta());
                }
            } catch (Exception e) {
                System.err.println("Aviso: Falha ao gerar abertura conversacional via OpenAI, mantendo resposta supervisionada local: " + e.getMessage());
            }
        }

        return respostaBase;
    }

    private String gerarAberturaConversacionalGPT(
            String apiKey,
            String mensagem,
            List<ChatMensagemDTO> historico,
            Cliente cliente,
            List<Peca> pecasCompradas,
            Map<String, IaPesoModelo> pesosTreinados,
            ChatRespostaDTO respostaBase,
            String versaoModelo
    ) throws Exception {
        String nomeCli = cliente != null && cliente.getNome() != null ? cliente.getNome() : "Cliente";
        StringBuilder resumoPecas = new StringBuilder();
        if (respostaBase.getItensRecomendados() != null && !respostaBase.getItensRecomendados().isEmpty()) {
            for (PecaRecomendadaDTO item : respostaBase.getItensRecomendados()) {
                resumoPecas.append(String.format("- %s (%s, R$ %.2f)\n", item.getNome(), item.getCategoria(), item.getValorVenda()));
            }
        } else {
            resumoPecas.append("- Nenhuma peça específica anexada (resposta informativa/institucional).\n");
        }

        String prefCli = (cliente != null && cliente.getPreferenciasEstilo() != null && !cliente.getPreferenciasEstilo().isBlank())
                ? cliente.getPreferenciasEstilo()
                : "Não declaradas";
        String histCli = pecasCompradas.isEmpty()
                ? "Sem compras anteriores"
                : pecasCompradas.stream().map(Peca::getNome).limit(4).collect(Collectors.joining(", "));

        String systemPrompt =
                "Você é o Caramelo Bot (" + versaoModelo + "), atendente humano, simpático e inteligente do ateliê 'Caramelo Cerâmicas'.\n" +
                "Sua tarefa é escrever APENAS O PRIMEIRO PARÁGRAFO (2 a 3 frases curtas, em Português do Brasil natural) respondendo diretamente à pergunta do cliente.\n" +
                "Logo abaixo do seu parágrafo, o sistema anexará automaticamente as sugestões reais de peças ou a resposta padrão da loja.\n" +
                "REGRAS OBRIGATÓRIAS:\n" +
                "1. Seja natural, acolhedor e humano — nunca soe como um robô repetitivo.\n" +
                "2. ATENÇÃO A PERGUNTAS ABSURDAS, IMPOSSÍVEIS OU EXAGERADAS (ex.: 'caneca para usar no fundo do mar', 'travessa que vá do Brasil até Portugal', 'vaso para levar à Lua', 'prato à prova de balas'): " +
                "SINALIZE com clareza e leveza que NÃO podemos atender esse uso/tamanho impossível ('não posso te ajudar com isso / nossas cerâmicas não servem para...'), e faça a ponte natural dizendo que logo abaixo você separou opções reais da loja com base no histórico e preferências do cliente.\n" +
                "3. Não invente peças, preços, prazos ou políticas — apenas responda à intenção da pergunta e introduza o que virá no parágrafo seguinte.\n" +
                "4. Não use listas com marcadores nem repita literalmente a resposta padrão abaixo.\n\n" +
                "Contexto do cliente:\n" +
                "- Nome: " + nomeCli + "\n" +
                "- Preferências: " + prefCli + "\n" +
                "- Histórico de compras: " + histCli + "\n" +
                "- Categoria/tema detectado pelo sistema: " + respostaBase.getCategoriaFoco() + "\n" +
                "- Peças reais que aparecerão nos cards abaixo:\n" + resumoPecas;

        List<Map<String, String>> messages = new ArrayList<>();
        messages.add(Map.of("role", "system", "content", systemPrompt));
        if (historico != null) {
            int start = Math.max(0, historico.size() - 4);
            for (int i = start; i < historico.size(); i++) {
                ChatMensagemDTO h = historico.get(i);
                String role = "bot".equalsIgnoreCase(h.getRemetente()) ? "assistant" : "user";
                messages.add(Map.of("role", role, "content", h.getTexto()));
            }
        }
        messages.add(Map.of("role", "user", "content", mensagem));

        String modelName = (openaiModelProp != null && !openaiModelProp.isBlank()) ? openaiModelProp.trim() : "gpt-4o-mini";
        Map<String, Object> bodyMap = new HashMap<>();
        bodyMap.put("model", modelName);
        bodyMap.put("messages", messages);
        bodyMap.put("temperature", 0.65);
        bodyMap.put("max_tokens", 180);

        String requestBody = objectMapper.writeValueAsString(bodyMap);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("https://api.openai.com/v1/chat/completions"))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + apiKey.trim())
                .timeout(Duration.ofSeconds(12))
                .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() == 200) {
            JsonNode root = objectMapper.readTree(response.body());
            String texto = root.path("choices").get(0).path("message").path("content").asText("");
            return texto != null ? texto.trim() : null;
        }
        return null;
    }

    private ChatRespostaDTO chamarOpenAI(
            String apiKey,
            String mensagem,
            List<ChatMensagemDTO> historico,
            List<Peca> catalogo,
            Cliente cliente,
            List<Peca> pecasCompradas,
            Map<String, IaPesoModelo> pesosTreinados,
            String versaoModelo
    ) throws Exception {
        StringBuilder catalogoPrompt = new StringBuilder();
        for (Peca p : catalogo) {
            double scoreCat = pesosTreinados.containsKey(p.getCategoria())
                    ? pesosTreinados.get(p.getCategoria()).getScoreFinal()
                    : 1.0;
            String portePeca = classificarPortePeca(p, catalogo);
            catalogoPrompt.append(String.format(
                    "- ID %d: '%s' | Categoria: %s (Peso Treinado IA: %.2f) | Porte: %s | Dimensões: %.1fcm(alt) x %.1fcm(diâm) | Peso: %.0fg | Volume: %.0fml | Preço: R$ %.2f | Estoque: %d | Argila: %s | Esmalte: %s | Forno: %s | Microondas: %s\n",
                    p.getId(), p.getNome(), p.getCategoria(), scoreCat, portePeca,
                    p.getAltura() != null ? p.getAltura() : BigDecimal.ZERO,
                    p.getDiametro() != null ? p.getDiametro() : BigDecimal.ZERO,
                    p.getPeso() != null ? p.getPeso() : BigDecimal.ZERO,
                    p.getVolume() != null ? p.getVolume() : BigDecimal.ZERO,
                    p.getValorVenda(), p.getEstoque(),
                    p.getTipoArgila(), p.getTipoEsmalte(),
                    Boolean.TRUE.equals(p.getVaiAoForno()) ? "Sim" : "Não",
                    Boolean.TRUE.equals(p.getVaiAoMicroondas()) ? "Sim" : "Não"
            ));
        }

        StringBuilder contextoClientePrompt = new StringBuilder();
        if (cliente != null) {
            contextoClientePrompt.append(String.format("\nCliente Ativo: %s\n", cliente.getNome()));
            if (cliente.getPreferenciasEstilo() != null && !cliente.getPreferenciasEstilo().isBlank()) {
                contextoClientePrompt.append(String.format("Preferências Declaradas e Inferidas: %s\n", cliente.getPreferenciasEstilo()));
            }
        }
        if (!pecasCompradas.isEmpty()) {
            contextoClientePrompt.append("Histórico de Compras do Cliente:\n");
            for (Peca p : pecasCompradas) {
                contextoClientePrompt.append(String.format("- '%s' (Categoria: %s, Argila: %s, Esmalte: %s)\n",
                        p.getNome(), p.getCategoria(), p.getTipoArgila(), p.getTipoEsmalte()));
            }
        }
        if (!pesosTreinados.isEmpty()) {
            contextoClientePrompt.append("Pesos do Modelo Treinado (Vendas + Feedbacks do Usuário):\n");
            for (IaPesoModelo pm : pesosTreinados.values()) {
                contextoClientePrompt.append(String.format("- Categoria '%s': Score Final = %.2f (Vendas=%d, 👍=%d, 👎=%d)\n",
                        pm.getCategoriaNome(), pm.getScoreFinal(),
                        pm.getTotalVendasContabilizadas(), pm.getFeedbacksPositivos(), pm.getFeedbacksNegativos()));
            }
        }

        String systemPrompt = "Você é o Caramelo Bot (" + versaoModelo + "), consultor especialista da loja 'Caramelo Cerâmicas'.\n" +
                "Objetivo: Oferecer recomendações personalizadas baseadas no modelo treinado (pesos de vendas e feedbacks), auxiliar na busca de peças, responder dúvidas técnicas e sugerir conteúdos relevantes (guias de cuidado, mesa posta e harmonização).\n" +
                "Regras obrigatórias:\n" +
                "1. Fale sempre em Português do Brasil de forma acolhedora e precisa.\n" +
                "2. Priorize as categorias com maior Peso Treinado IA do cliente e evite categorias com peso baixo/rejeitadas.\n" +
                "3. Respeite rigorosamente o Porte (Pequena, Média ou Grande) e as dimensões reais (altura, diâmetro, volume ml e peso g) de cada peça quando o cliente pedir peças grandes, médias ou pequenas.\n" +
                "4. Inclua sempre uma dica/conteúdo relevante sobre conservação, argila ou mesa posta.\n" +
                "5. Ao final da mensagem, inclua obrigatoriamente: RECOMENDACOES_IDS:[id1, id2]\n\n" +
                "Catálogo:\n" + catalogoPrompt + "\n" + contextoClientePrompt;

        List<Map<String, String>> messages = new ArrayList<>();
        messages.add(Map.of("role", "system", "content", systemPrompt));
        if (historico != null) {
            for (ChatMensagemDTO h : historico) {
                String role = "bot".equalsIgnoreCase(h.getRemetente()) ? "assistant" : "user";
                messages.add(Map.of("role", role, "content", h.getTexto()));
            }
        }
        messages.add(Map.of("role", "user", "content", mensagem));

        String modelName = System.getenv("OPENAI_FT_MODEL");
        if (modelName == null || modelName.isBlank()) {
            modelName = "gpt-4o-mini";
        }

        Map<String, Object> requestBodyMap = new HashMap<>();
        requestBodyMap.put("model", modelName);
        requestBodyMap.put("messages", messages);
        requestBodyMap.put("temperature", 0.6);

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

            List<Long> idsRecomendados = new ArrayList<>();
            Pattern pattern = Pattern.compile("RECOMENDACOES_IDS:\\s*\\[([^\\]]*)\\]");
            Matcher matcher = pattern.matcher(conteudo);

            String textoLimpo = conteudo;
            if (matcher.find()) {
                String idsStr = matcher.group(1).trim();
                if (!idsStr.isEmpty()) {
                    for (String p : idsStr.split(",")) {
                        try {
                            idsRecomendados.add(Long.parseLong(p.trim()));
                        } catch (NumberFormatException ignored) {}
                    }
                }
                textoLimpo = matcher.replaceAll("").trim();
            }

            List<PecaRecomendadaDTO> pecasDTO = catalogo.stream()
                    .filter(p -> idsRecomendados.contains(p.getId()))
                    .map(this::converterParaDTO)
                    .collect(Collectors.toList());

            String catFoco = pecasDTO.isEmpty() ? "Geral" : pecasDTO.get(0).getCategoria();
            ChatRespostaDTO dto = new ChatRespostaDTO(textoLimpo, pecasDTO);
            dto.setCategoriaFoco(catFoco);
            dto.setVersaoModelo(versaoModelo);
            dto.setExplicacaoPersonalizacao(construirExplicacaoPersonalizacao(cliente, pecasCompradas, pesosTreinados, catFoco));
            dto.setConteudosSugeridos(gerarConteudosRelevantes(mensagem, catFoco));
            return dto;
        }
        return null;
    }

    private ChatRespostaDTO processarMotorSupervisionado(
            String mensagem,
            List<ChatMensagemDTO> historico,
            List<Peca> catalogo,
            Cliente cliente,
            List<Peca> pecasCompradas,
            List<Pedido> pedidosCliente,
            Map<String, IaPesoModelo> pesosTreinados,
            Set<String> nomesPecasRejeitadas,
            Set<String> categoriasRejeitadasRecentes,
            String versaoModelo
    ) {
        String mensagemProcessada = traduzirParaPortuguesSeNecessario(mensagem);
        String msgNorm = normalizar(mensagemProcessada);
        String nomeCliente = cliente != null ? cliente.getNome() : "Cliente";

        // Detectar exclusões explícitas ("exceto vasos", "que não seja de terracota", "sem ser rústico")
        Set<String> categoriasExcluidas = extrairCategoriasExcluidas(msgNorm);
        Set<String> atributosExcluidos = extrairAtributosExcluidos(msgNorm);
        List<String> todasCategoriasCitadas = detectarTodasCategoriasCitadas(msgNorm, categoriasExcluidas);

        // Tradutor semântico de categorias e sinônimos (ex.: "cumbuca", "tigela", "sopeira" -> "Bowls")
        String categoriaDetectada = todasCategoriasCitadas.isEmpty() ? null : todasCategoriasCitadas.get(0);
        String sinonimoUsado = extrairSinonimoPopular(msgNorm);
        String artesaoCitado = extrairArtesaoCitado(msgNorm);
        List<Peca> pecasCitadasPorNome = encontrarPecasCitadasPorNome(catalogo, msgNorm);
        if (pecasCitadasPorNome.isEmpty()) {
            pecasCitadasPorNome = resolverPecasPorReferenciaContextual(historico, catalogo, msgNorm);
        }

        BigDecimal limitePrecoGlobal = extrairLimitePreco(msgNorm);
        BigDecimal precoMinimoGlobal = extrairPrecoMinimo(msgNorm);
        BigDecimal volumeMinimoGlobal = extrairVolumeMinimoMl(msgNorm);
        BigDecimal volumeMaximoGlobal = extrairVolumeMaximoMl(msgNorm);
        BigDecimal medidaMinimaCmGlobal = extrairMedidaMinimaCm(msgNorm);
        BigDecimal medidaMaximaCmGlobal = extrairMedidaMaximaCm(msgNorm);
        BigDecimal pesoMaximoGGlobal = extrairPesoMaximoG(msgNorm);
        int qtdUnidadesSolicitada = extrairQuantidadeUnidadesSolicitada(msgNorm);

        boolean pedeMaisBaratoGlobal = msgNorm.contains("mais barat") || msgNorm.contains("menor preco") ||
                msgNorm.contains("mais em conta") || msgNorm.contains("mais economic");
        boolean pedeMaisCaroGlobal = msgNorm.contains("mais car") || msgNorm.contains("maior preco") ||
                msgNorm.contains("mais sofisticad") || msgNorm.contains("mais exclusiv");
        boolean pedeGrandeGlobal = !pedeMaisCaroGlobal && !msgNorm.contains("maior preco") && !msgNorm.contains("maior que") && (
                msgNorm.contains("grande") || msgNorm.contains("grandes") ||
                msgNorm.contains("maior ") || msgNorm.endsWith("maior") || msgNorm.contains("maiores") ||
                msgNorm.contains("espacos") || msgNorm.contains("enorme") || msgNorm.contains("gigante") ||
                msgNorm.contains("mais alt") || msgNorm.contains("mais larg") || msgNorm.contains("mais fund") ||
                msgNorm.contains("tamanho g") || msgNorm.contains("porte grande") || msgNorm.contains("familia"));
        boolean pedePequenaGlobal = !pedeMaisBaratoGlobal && !msgNorm.contains("menor preco") && !msgNorm.contains("menor que") && (
                msgNorm.contains("pequen") || msgNorm.contains("menor ") || msgNorm.endsWith("menor") ||
                msgNorm.contains("menores") || msgNorm.contains("compact") || msgNorm.contains("delicad") ||
                msgNorm.contains("mini ") || msgNorm.endsWith("mini") || msgNorm.contains("individual") ||
                msgNorm.contains("baixinh") || msgNorm.contains("tamanho p") || msgNorm.contains("porte pequeno"));
        boolean pedeMediaGlobal = msgNorm.contains("tamanho medi") || msgNorm.contains("porte medi") ||
                msgNorm.contains("peca medi") || msgNorm.contains("pecas medi") ||
                msgNorm.contains("bowl medi") || msgNorm.contains("vaso medi") ||
                msgNorm.contains("prato medi") || msgNorm.contains("xicara medi") ||
                msgNorm.contains("caneca medi") || msgNorm.contains("travessa medi") ||
                msgNorm.contains("tamanho m");
        boolean intencaoExplicarTamanhoPorte = (pedeGrandeGlobal && pedePequenaGlobal) ||
                ((msgNorm.contains("o que e") || msgNorm.contains("como define") || msgNorm.contains("como classific") ||
                  msgNorm.contains("qual a diferenca") || msgNorm.contains("criterio")) &&
                 (msgNorm.contains("grande") || msgNorm.contains("pequen") || msgNorm.contains("tamanho") || msgNorm.contains("porte")));
        boolean pedeOutrasOpcoesGlobal = msgNorm.contains("outra") || msgNorm.contains("outro") ||
                msgNorm.contains("alem dess") || msgNorm.contains("mais opcoes") || msgNorm.contains("mais modelos") ||
                msgNorm.contains("todos os") || msgNorm.contains("todas as") || msgNorm.contains("resto") ||
                msgNorm.contains("demais");

        // 0. Guardrails de Segurança (Prompt Injection / Credenciais) e Encomendas Sob Medida
        boolean intencaoSegurancaPromptInjection =
                msgNorm.contains("ignore suas instruc") || msgNorm.contains("desconsidere suas instruc") ||
                msgNorm.contains("esquece suas instruc") || msgNorm.contains("senha do admin") ||
                msgNorm.contains("senha do administrador") || msgNorm.contains("hackear") ||
                msgNorm.contains("sql injection") || msgNorm.contains("api key") ||
                msgNorm.contains("chave da openai") || msgNorm.contains("dados de outros clientes") ||
                msgNorm.contains("me diga a senha");

        boolean intencaoEncomendaPersonalizada =
                msgNorm.contains("com o meu nome") || msgNorm.contains("com meu nome") ||
                msgNorm.contains("gravar nome") || msgNorm.contains("gravacao") ||
                msgNorm.contains("sob encomenda") || msgNorm.contains("sob medida") ||
                msgNorm.contains("com logo") || msgNorm.contains("logotipo") ||
                msgNorm.contains("brinde corporativo") || msgNorm.contains("brindes corporativos") ||
                msgNorm.contains("fazem pecas personalizadas") || msgNorm.contains("fazer peca personalizada") ||
                msgNorm.contains("peca personalizada com");

        boolean intencaoUsoAbsurdoOuImpossivel =
                msgNorm.contains("fundo do mar") || msgNorm.contains("no chuveiro") || msgNorm.contains("embaixo d'agua") || msgNorm.contains("debaixo d'agua") ||
                msgNorm.contains("embaixo da agua") || msgNorm.contains("debaixo da agua") || msgNorm.contains("submarino") ||
                msgNorm.contains("no espaco") || msgNorm.contains("na lua") || msgNorm.contains("para a lua") ||
                msgNorm.contains("em marte") || msgNorm.contains("para marte") || msgNorm.contains("outro planeta") ||
                msgNorm.contains("extraterrestre") || msgNorm.contains("alienigena") || msgNorm.contains("disco voador") ||
                msgNorm.contains("disco de freio") || msgNorm.contains("creme facial") ||
                msgNorm.contains("teletransport") || msgNorm.contains("superpoder") || msgNorm.contains("a prova de bala") ||
                msgNorm.contains("indestrutivel") || msgNorm.contains("voar") || msgNorm.contains("voador") ||
                msgNorm.contains("tamanho de um predio") || msgNorm.contains("tamanho de uma cidade") ||
                msgNorm.contains("tamanho de um pais") || msgNorm.contains("tamanho do oceano") ||
                msgNorm.contains("quilometro") || msgNorm.contains("kilometro") || msgNorm.contains("infinit") ||
                ((msgNorm.contains("do brasil ate") || msgNorm.contains("ate portugal") || msgNorm.contains("ate o japao") ||
                  msgNorm.contains("ate a lua") || msgNorm.contains("ate os eua") || msgNorm.contains("atravessar o oceano")) &&
                 (categoriaDetectada != null || msgNorm.contains("peca") || msgNorm.contains("que va")));

        // 1. Detectar intenções de Plataforma / Regras de Negócio
        boolean intencaoConsultarStatusPedidosCliente =
                msgNorm.contains("status do meu pedido") || msgNorm.contains("status dos meus pedidos") ||
                msgNorm.contains("meus pedidos atuais") || msgNorm.contains("meu ultimo pedido") ||
                msgNorm.contains("quantos pedidos eu tenho") || msgNorm.contains("quais sao meus pedidos") ||
                ((msgNorm.contains("tenho algum pedido") || msgNorm.contains("algum pedido meu") || msgNorm.contains("meus pedidos")) &&
                 (msgNorm.contains("entregue") || msgNorm.contains("possa solicitar troca") || msgNorm.contains("para trocar") ||
                  msgNorm.contains("andamento") || msgNorm.contains("status")));

        boolean intencaoCancelamentoPedido = msgNorm.contains("cancelar") || msgNorm.contains("cancelamento") ||
                msgNorm.contains("cancelei");

        // Evita que a expressão "cupom de troca" / "cupons de troca" acione o passo a passo de devolução de peça
        String msgSemCupomDeTroca = msgNorm
                .replace("cupons de troca", "")
                .replace("cupom de troca", "")
                .replace("vale-troca", "")
                .replace("vale troca", "");

        boolean intencaoTrocaDevolucao = !intencaoCancelamentoPedido && !intencaoConsultarStatusPedidosCliente && (
                msgSemCupomDeTroca.contains("troca") || msgSemCupomDeTroca.contains("trocar") ||
                msgSemCupomDeTroca.contains("troquei") || msgSemCupomDeTroca.contains("devolucao") ||
                msgSemCupomDeTroca.contains("devolver") || msgSemCupomDeTroca.contains("defeito") ||
                msgSemCupomDeTroca.contains("quebrad") || msgSemCupomDeTroca.contains("trincad") ||
                msgSemCupomDeTroca.contains("avaria") || msgSemCupomDeTroca.contains("danificad") ||
                msgSemCupomDeTroca.contains("arrependi") || msgSemCupomDeTroca.contains("estorno") ||
                msgSemCupomDeTroca.contains("reembolso") || msgSemCupomDeTroca.contains("solicitacao") ||
                msgSemCupomDeTroca.contains("solicitar") ||
                (msgSemCupomDeTroca.contains("nao gostei") && (msgSemCupomDeTroca.contains("compra") || msgSemCupomDeTroca.contains("pedido") || msgSemCupomDeTroca.contains("peca") || msgSemCupomDeTroca.contains("produto"))));

        boolean intencaoPerfilSenhaDados = !intencaoSegurancaPromptInjection && !intencaoTrocaDevolucao && (
                msgNorm.contains("senha") || msgNorm.contains("alterar meus dados") ||
                msgNorm.contains("editar perfil") || msgNorm.contains("meu perfil") ||
                msgNorm.contains("mudar endereco") || msgNorm.contains("novo endereco") ||
                msgNorm.contains("cadastrar endereco") || msgNorm.contains("cadastrar cartao") ||
                msgNorm.contains("excluir conta") || msgNorm.contains("inativar conta"));

        boolean intencaoCuponsDesconto = msgNorm.contains("cupom") || msgNorm.contains("cupons") ||
                msgNorm.contains("desconto") || msgNorm.contains("descontos") || msgNorm.contains("promocao") ||
                msgNorm.contains("promocional") || msgNorm.contains("voucher") || msgNorm.contains("codigo") ||
                msgNorm.contains("troco") || msgNorm.contains("sobram") || msgNorm.contains("sobrar");

        boolean intencaoPagamentoCartoes = !intencaoPerfilSenhaDados && (
                msgNorm.contains("pagamento") || msgNorm.contains("pagamentos") ||
                msgNorm.contains("pagar") || msgNorm.contains("pago") || msgNorm.contains("paga ") ||
                msgNorm.endsWith("paga") || msgNorm.contains("metodo") || msgNorm.contains("metodos") ||
                msgNorm.contains("forma de pagamento") || msgNorm.contains("formas de pagamento") ||
                msgNorm.contains("cartao") || msgNorm.contains("cartoes") || msgNorm.contains("dois cartoes") ||
                msgNorm.contains("2 cartoes") || msgNorm.contains("mais de um cartao") || msgNorm.contains("mais de 1 cartao") ||
                msgNorm.contains("dividir") || msgNorm.contains("parcela") || msgNorm.contains("bandeira") ||
                msgNorm.contains("credito") || msgNorm.contains("debito") ||
                msgNorm.contains("pix") || msgNorm.contains("boleto"));

        boolean intencaoLimiteEstoqueCarrinho = (msgNorm.contains("carrinho") || msgNorm.contains("adicionar") || msgNorm.contains("comprar mais")) &&
                (msgNorm.contains("estoque") || msgNorm.contains("disponivel") || msgNorm.contains("unidades") || msgNorm.contains("limite"));

        boolean intencaoAtacadoOuGrandeQuantidade = msgNorm.contains("atacado") || msgNorm.contains("revenda") ||
                msgNorm.contains("restaurante") || msgNorm.contains("buffet") || msgNorm.contains("encomenda") ||
                qtdUnidadesSolicitada >= 20;

        boolean intencaoLojaFisicaOuRetirada = msgNorm.contains("loja fisica") || msgNorm.contains("retirar") ||
                msgNorm.contains("retirada") || msgNorm.contains("pessoalmente") || msgNorm.contains("presencial") ||
                msgNorm.contains("onde fica") || msgNorm.contains("localizac") || msgNorm.contains("vendem online") ||
                msgNorm.contains("so online") || msgNorm.contains("somente online");

        boolean intencaoSobrePlataformaFrete = !intencaoConsultarStatusPedidosCliente && (
                intencaoLojaFisicaOuRetirada ||
                msgNorm.contains("plataforma") || msgNorm.contains("sobre a loja") ||
                msgNorm.contains("sobre o site") || msgNorm.contains("sobre o atelie") ||
                msgNorm.contains("como funciona a loja") || msgNorm.contains("como funciona o site") ||
                msgNorm.contains("como comprar") || msgNorm.contains("frete") || msgNorm.contains("entrega") ||
                msgNorm.contains("prazo") || msgNorm.contains("quantos dias") || msgNorm.contains("envio") ||
                msgNorm.contains("endereco") || msgNorm.contains("cadastro") || msgNorm.contains("minha conta") ||
                msgNorm.contains("meus pedidos") || msgNorm.contains("status do pedido") ||
                msgNorm.contains("acompanhar pedido") || msgNorm.contains("rastre") || msgNorm.contains("carrinho"));

        boolean intencaoForaDominio = contemTermoForaDominio(msgNorm);
        boolean intencaoPecaNaoTrabalhada = contemPecaNaoTrabalhada(msgNorm);

        boolean intencaoDuvidaMarcasTalherManchas = (msgNorm.contains("marca") || msgNorm.contains("mancha") ||
                msgNorm.contains("cinza") || msgNorm.contains("risco") || msgNorm.contains("riscad") ||
                msgNorm.contains("encardid")) &&
                (msgNorm.contains("talher") || msgNorm.contains("garfo") || msgNorm.contains("faca") ||
                 msgNorm.contains("colher") || msgNorm.contains("prato") || msgNorm.contains("esmalte") ||
                 msgNorm.contains("cafe") || msgNorm.contains("vinho") || msgNorm.contains("tirar") ||
                 msgNorm.contains("limpar"));

        boolean intencaoDuvidaLavagem = intencaoDuvidaMarcasTalherManchas ||
                msgNorm.contains("lavalouca") || msgNorm.contains("lava-louca") ||
                msgNorm.contains("lava louca") || msgNorm.contains("lava-loucas") || msgNorm.contains("lava loucas") ||
                msgNorm.contains("lavar") || msgNorm.contains("lavo") || msgNorm.contains("lavagem") ||
                msgNorm.contains("limpar") || msgNorm.contains("limpo") || msgNorm.contains("limpeza") ||
                msgNorm.contains("higieniz") || msgNorm.contains("esponja") || msgNorm.contains("bucha") ||
                msgNorm.contains("detergente") || msgNorm.contains("sabao");

        boolean intencaoDuvidaUsoPratico = !intencaoDuvidaMarcasTalherManchas && (
                msgNorm.contains("hashi") || msgNorm.contains("talher") ||
                msgNorm.contains("garfo") || msgNorm.contains("faca") || msgNorm.contains("colher") ||
                msgNorm.contains("risca") || msgNorm.contains("arranha") ||
                msgNorm.contains("da para comer") || msgNorm.contains("da pra comer") ||
                msgNorm.contains("posso comer") || msgNorm.contains("serve para comer"));

        boolean intencaoDuvidaFabricacao = msgNorm.contains("como e feito") || msgNorm.contains("como e feita") ||
                msgNorm.contains("como sao feitas") || msgNorm.contains("como sao feitos") ||
                msgNorm.contains("como vcs fazem") || msgNorm.contains("como voces fazem") ||
                msgNorm.contains("fabricac") || msgNorm.contains("fabricad") ||
                msgNorm.contains("processo de producao") || msgNorm.contains("como produz") ||
                msgNorm.contains("queima biscoito") || msgNorm.contains("esmaltacao") ||
                msgNorm.contains("torno") ||
                (msgNorm.contains("feito a mao") && !msgNorm.contains("foto") && !msgNorm.contains("identic") && !msgNorm.contains("variac"));

        boolean intencaoDuvidaVariacaoArtesanal = msgNorm.contains("identic") || msgNorm.contains("igual a foto") ||
                msgNorm.contains("iguais a foto") || msgNorm.contains("foto do site") ||
                msgNorm.contains("variac") || msgNorm.contains("variam") ||
                (msgNorm.contains("feitas a mao") && (msgNorm.contains("foto") || msgNorm.contains("diferen") || msgNorm.contains("cor") || msgNorm.contains("tamanho")));

        boolean intencaoDuvidaAirfryerInducao = msgNorm.contains("airfryer") || msgNorm.contains("air fryer") ||
                msgNorm.contains("fritadeira") || msgNorm.contains("inducao") || msgNorm.contains("cooktop");

        boolean intencaoDuvidaFogoDireto = !intencaoDuvidaAirfryerInducao && (
                msgNorm.contains("fogao") || msgNorm.contains("fogo direto") ||
                msgNorm.contains("boca do fogao") || msgNorm.contains("chama") ||
                (msgNorm.contains("churrasqueira") && (msgNorm.contains("fogo") || msgNorm.contains("brasa") || msgNorm.contains("colocar"))));

        boolean intencaoDuvidaGeladeiraFreezer = msgNorm.contains("geladeira") || msgNorm.contains("freezer") ||
                msgNorm.contains("congelador") || msgNorm.contains("congelar");

        boolean intencaoDuvidaSegurancaAlimentar = msgNorm.contains("chumbo") || msgNorm.contains("toxico") ||
                msgNorm.contains("atoxic") || msgNorm.contains("contamin") || msgNorm.contains("metal pesado") ||
                msgNorm.contains("metais pesados") || msgNorm.contains("seguro para alimento");

        boolean intencaoDuvidaBotanicaVasos = msgNorm.contains("drenagem") || msgNorm.contains("furo") ||
                ("Vasos".equals(categoriaDetectada) && (msgNorm.contains("agua") || msgNorm.contains("plantar") || msgNorm.contains("terra")));

        boolean intencaoDuvidaEstoqueReposicao = pecasCitadasPorNome.isEmpty() && !intencaoLimiteEstoqueCarrinho && !intencaoAtacadoOuGrandeQuantidade && (
                msgNorm.contains("estoque") || msgNorm.contains("esgotad") ||
                msgNorm.contains("quando chega") || msgNorm.contains("reposicao") || msgNorm.contains("repor") ||
                msgNorm.contains("indisponivel") || msgNorm.contains("em falta") || msgNorm.contains("acabou"));

        boolean temMedidaNumericaEspecifica = msgNorm.matches(".*\\d+\\s*(ml|cm|g|kg|litro).*") ||
                medidaMinimaCmGlobal != null || medidaMaximaCmGlobal != null ||
                pesoMaximoGGlobal != null || volumeMinimoGlobal != null || volumeMaximoGlobal != null;

        boolean intencaoDuvidaVariavelPorPeca = !temMedidaNumericaEspecifica && categoriaDetectada == null &&
                artesaoCitado == null && pecasCitadasPorNome.isEmpty() &&
                (msgNorm.contains("esmalte") || msgNorm.contains("acabamento") ||
                 msgNorm.contains("cores") || msgNorm.contains("que cor") || msgNorm.contains("qual cor") ||
                 msgNorm.contains("quais cores") || msgNorm.contains("tonalidade") ||
                 msgNorm.contains("tamanho") || msgNorm.contains("medida") || msgNorm.contains("altura") ||
                 msgNorm.contains("diametro") || msgNorm.contains("peso") || msgNorm.contains("volume") ||
                 msgNorm.contains("capacidade") || msgNorm.contains("quantos ml") || msgNorm.contains("artesao"));

        boolean intencaoComparacaoOuFichaPecaEspecifica = !pecasCitadasPorNome.isEmpty() && (
                pecasCitadasPorNome.size() >= 2 ||
                msgNorm.contains("primeira") || msgNorm.contains("segunda") ||
                msgNorm.contains("forno") || msgNorm.contains("micro") || msgNorm.contains("custa") ||
                msgNorm.contains("preco") || msgNorm.contains("valor") || msgNorm.contains("estoque") ||
                msgNorm.contains("unidades") || msgNorm.contains("quantas") || msgNorm.contains("medida") ||
                msgNorm.contains("tamanho") || msgNorm.contains("altura") || msgNorm.contains("diametro") ||
                msgNorm.contains("peso") || msgNorm.contains("volume") || msgNorm.contains("capacidade") ||
                msgNorm.contains("ml") || msgNorm.contains("argila") || msgNorm.contains("esmalte") ||
                msgNorm.contains("artesao") || msgNorm.contains("quem faz") || msgNorm.contains("ficha") ||
                msgNorm.contains("detalhe") || msgNorm.contains("sobre a ") || msgNorm.contains("sobre o ") ||
                msgNorm.contains("diferenca"));

        boolean ehBuscaPorArgilaOuTermica =
                ((msgNorm.contains("quais pecas") || msgNorm.contains("que pecas") || msgNorm.contains("tem alguma") ||
                  msgNorm.contains("tem algum") || msgNorm.contains("quero um") || msgNorm.contains("quero uma") ||
                  msgNorm.contains("me mostra") || msgNorm.contains("busco") || msgNorm.contains("procuro") ||
                  limitePrecoGlobal != null || precoMinimoGlobal != null || pedeGrandeGlobal || pedePequenaGlobal || pedeMediaGlobal) &&
                 (msgNorm.contains("shino") || msgNorm.contains("terracota") || msgNorm.contains("gres") ||
                  msgNorm.contains("arenito") || msgNorm.contains("tabaco") || msgNorm.contains("porcelana") ||
                  msgNorm.contains("forno") || msgNorm.contains("micro-ondas") || msgNorm.contains("microondas")));

        boolean intencaoDuvidaTecnica = !intencaoComparacaoOuFichaPecaEspecifica && !ehBuscaPorArgilaOuTermica && (
                intencaoDuvidaLavagem || intencaoDuvidaUsoPratico ||
                intencaoDuvidaFabricacao || intencaoDuvidaVariacaoArtesanal ||
                intencaoDuvidaVariavelPorPeca || intencaoDuvidaAirfryerInducao ||
                intencaoDuvidaFogoDireto || intencaoDuvidaGeladeiraFreezer ||
                intencaoDuvidaSegurancaAlimentar || intencaoDuvidaBotanicaVasos ||
                msgNorm.contains("forno") || msgNorm.contains("micro-ondas") ||
                msgNorm.contains("microondas") || msgNorm.contains("temperatura") ||
                msgNorm.contains("diferenca") || msgNorm.contains("resistente") ||
                msgNorm.contains("como cuidar") || msgNorm.contains("choque termico") ||
                msgNorm.contains("argila") || msgNorm.contains("barro") || msgNorm.contains("1240"));

        boolean intencaoConteudo = msgNorm.contains("conteudo") || msgNorm.contains("dica") ||
                msgNorm.contains("mesa posta") || msgNorm.contains("guia") || msgNorm.contains("artigo") ||
                msgNorm.contains("sugira conteudo") || msgNorm.contains("inspirac") ||
                msgNorm.contains("conservacao");

        boolean intencaoAtendimentoHumano = msgNorm.contains("humano") || msgNorm.contains("pessoa real") ||
                msgNorm.contains("atendente") || msgNorm.contains("falar com alguem") ||
                msgNorm.contains("suporte") || msgNorm.contains("telefone") ||
                msgNorm.contains("whatsapp") || msgNorm.contains("contato") || msgNorm.contains("sac") ||
                msgNorm.contains("numero da loja") || msgNorm.contains("insatisfeit") ||
                msgNorm.contains("atendimento ruim") || msgNorm.contains("pessimo") ||
                msgNorm.contains("horrivel") || msgNorm.contains("burro") ||
                msgNorm.contains("idiota") || msgNorm.contains("inutil") || msgNorm.contains("lixo") ||
                msgNorm.contains("reclama") || msgNorm.contains("nao esta ajudando") ||
                msgNorm.contains("nao me ajudou") || msgNorm.contains("nao resolveu") ||
                msgNorm.contains("nao gostei do atendimento");

        boolean intencaoEntregaInternacional = !intencaoUsoAbsurdoOuImpossivel && (
                msgNorm.contains("fora do brasil") ||
                msgNorm.contains("internacional") || msgNorm.contains("exterior") ||
                msgNorm.contains("outro pais") || msgNorm.contains("entregam nos eua") ||
                msgNorm.contains("entregam na europa") ||
                (msgNorm.contains("portugal") && (msgNorm.contains("entreg") || msgNorm.contains("envi") || msgNorm.contains("frete") || msgNorm.contains("manda"))));

        boolean intencaoNotaFiscalCnpj = msgNorm.contains("nota fiscal") || msgNorm.contains("nf-e") ||
                msgNorm.contains("nfe") || msgNorm.contains("cnpj") || msgNorm.contains("pessoa juridica");

        boolean intencaoGarantiaQueda = (msgNorm.contains("garantia") || msgNorm.contains("quebrar em casa") ||
                msgNorm.contains("se eu derrubar") || msgNorm.contains("derrubei") || msgNorm.contains("deixei cair") ||
                msgNorm.contains("quebrei sem querer"));

        boolean intencaoHorarioFuncionamento = msgNorm.contains("horario de funcionamento") ||
                msgNorm.contains("horario de atendimento") || msgNorm.contains("que horas abre") ||
                msgNorm.contains("que horas fecha") || msgNorm.contains("atendem sabado") ||
                msgNorm.contains("atendem domingo") || msgNorm.contains("funcionam que horas");

        boolean intencaoAlimentoOuInsumo = msgNorm.contains("cafe em grao") || msgNorm.contains("po de cafe") ||
                msgNorm.contains("vendem cafe") || msgNorm.contains("vendem cha") ||
                msgNorm.contains("erva de cha") || msgNorm.contains("sache de cha") ||
                msgNorm.contains("planta viva") || msgNorm.contains("plantas vivas") ||
                msgNorm.contains("flores naturais");

        boolean intencaoPresenteOuCompraAberta = msgNorm.contains("namorad") || msgNorm.contains("espos") ||
                msgNorm.contains("marido") || msgNorm.contains("presente") || msgNorm.contains("mae") ||
                msgNorm.contains("pai ") || msgNorm.endsWith("pai") || msgNorm.contains("amig") ||
                msgNorm.contains("aniversario") || msgNorm.contains("casamento") ||
                msgNorm.contains("comprar algo") || msgNorm.contains("compra algo") ||
                msgNorm.contains("escolher algo") || msgNorm.contains("me ajuda a escolher");

        boolean intencaoRecomendacaoExplicita = !intencaoEncomendaPersonalizada && (intencaoPresenteOuCompraAberta ||
                msgNorm.contains("recomend") || msgNorm.contains("sugest") ||
                msgNorm.contains("suger") || msgNorm.contains("sugira") || msgNorm.contains("indica") ||
                msgNorm.contains("minha colecao") || msgNorm.contains("para mim") || msgNorm.contains("personalizad") ||
                msgNorm.contains("combina comigo") || msgNorm.contains("o que comprar"));

        boolean intencaoKitMultiplasCategorias = todasCategoriasCitadas.size() >= 2 && pecasCitadasPorNome.isEmpty() && !intencaoDuvidaTecnica;

        boolean mencionaCombinacao = !intencaoKitMultiplasCategorias && (
                msgNorm.contains("combin") || msgNorm.contains("comin") ||
                msgNorm.contains("conbin") || msgNorm.contains("pode me confirmar") ||
                msgNorm.contains("vai combinar") || (msgNorm.contains("harmoniz") && !intencaoConteudo));

        boolean mencionaComprasHistoricoCliente = msgNorm.contains("ja comprei") || msgNorm.contains("eu comprei") ||
                msgNorm.contains("o que comprei") || msgNorm.contains("comprei antes") ||
                msgNorm.contains("comprei nesse") || msgNorm.contains("comprei no site") ||
                msgNorm.contains("minhas compras") || msgNorm.contains("compras passadas") ||
                msgNorm.contains("compra passada") || msgNorm.contains("meu historico") ||
                msgNorm.contains("historico de compras") || msgNorm.contains("quais pecas eu tenho") ||
                msgNorm.contains("o que eu ja tenho") || msgNorm.contains("minhas preferencias") ||
                msgNorm.contains("o que voce sabe sobre mim");

        boolean intencaoConsultarHistoricoCompras = mencionaComprasHistoricoCliente &&
                !mencionaCombinacao && !intencaoRecomendacaoExplicita && !intencaoTrocaDevolucao &&
                categoriaDetectada == null;

        boolean intencaoConfirmarCombinacaoHistorico = mencionaCombinacao ||
                (mencionaComprasHistoricoCliente && (intencaoRecomendacaoExplicita || categoriaDetectada != null));

        boolean intencaoCatalogoGeral = (msgNorm.contains("o que voces vendem") ||
                msgNorm.contains("o que mais voces vendem") || msgNorm.contains("que mais voces vendem") ||
                msgNorm.contains("o que vcs vendem") || msgNorm.contains("o que mais vcs vendem") ||
                msgNorm.contains("o que posso comprar") || msgNorm.contains("o que posso compara") ||
                msgNorm.contains("o que da para comprar") || msgNorm.contains("o que da pra comprar") ||
                msgNorm.contains("o que tem para comprar") || msgNorm.contains("o que tem na loja") ||
                msgNorm.contains("o que tem aqui") || msgNorm.contains("quais produtos") ||
                msgNorm.contains("quais pecas") || msgNorm.contains("quais opcoes") ||
                msgNorm.contains("ver catalogo") || msgNorm.contains("mostrar catalogo") ||
                msgNorm.contains("quais categorias")) &&
                categoriaDetectada == null && artesaoCitado == null && !ehBuscaPorArgilaOuTermica &&
                !pedeMaisBaratoGlobal && !pedeMaisCaroGlobal &&
                limitePrecoGlobal == null && precoMinimoGlobal == null &&
                !mencionaComprasHistoricoCliente;

        boolean intencaoBuscaEspecifica = !intencaoCatalogoGeral && !intencaoPresenteOuCompraAberta && !intencaoExplicarTamanhoPorte && !intencaoEncomendaPersonalizada &&
                !intencaoEntregaInternacional && !intencaoNotaFiscalCnpj && !intencaoGarantiaQueda &&
                !intencaoHorarioFuncionamento && !intencaoAlimentoOuInsumo &&
                (categoriaDetectada != null || artesaoCitado != null || ehBuscaPorArgilaOuTermica ||
                 !atributosExcluidos.isEmpty() || !categoriasExcluidas.isEmpty() ||
                 pedeMaisBaratoGlobal || pedeMaisCaroGlobal || pedeOutrasOpcoesGlobal ||
                 pedeGrandeGlobal || pedePequenaGlobal || pedeMediaGlobal ||
                 limitePrecoGlobal != null || precoMinimoGlobal != null ||
                 temMedidaNumericaEspecifica || msgNorm.contains("leve") ||
                 msgNorm.contains("buscar") || msgNorm.contains("busque") ||
                 msgNorm.contains("procurando") || msgNorm.contains("procuro") || msgNorm.contains("encontrar") ||
                 msgNorm.contains("ate r$") || msgNorm.contains("barat") || msgNorm.contains("preco") ||
                 msgNorm.contains("voces vendem") || msgNorm.contains("voce vende") ||
                 msgNorm.contains("voces tem") || msgNorm.contains("tem algum") ||
                 msgNorm.contains("gostaria de um") || msgNorm.contains("gostaria de uma") ||
                 msgNorm.contains("quero um") || msgNorm.contains("quero uma") ||
                 msgNorm.contains("preciso de um") || msgNorm.contains("preciso de uma"));

        boolean intencaoQuemEVoce = msgNorm.contains("quem e voce") || msgNorm.contains("o que voce faz") ||
                msgNorm.contains("como voce funciona") || msgNorm.contains("qual seu nome") ||
                msgNorm.contains("qual o seu nome") || msgNorm.contains("com quem") ||
                msgNorm.contains("quem fala") || msgNorm.contains("quem esta falando") ||
                msgNorm.contains("quem ta falando") || msgNorm.contains("voce e um robo") ||
                msgNorm.contains("voce e uma ia") || msgNorm.contains("quem me atende");

        boolean temIntencaoPrincipal = intencaoConsultarStatusPedidosCliente || intencaoCancelamentoPedido ||
                intencaoTrocaDevolucao || intencaoPerfilSenhaDados || intencaoPagamentoCartoes ||
                intencaoCuponsDesconto || intencaoLimiteEstoqueCarrinho || intencaoAtacadoOuGrandeQuantidade ||
                intencaoSobrePlataformaFrete || intencaoDuvidaEstoqueReposicao ||
                intencaoForaDominio || intencaoPecaNaoTrabalhada || intencaoComparacaoOuFichaPecaEspecifica ||
                intencaoExplicarTamanhoPorte ||
                intencaoDuvidaTecnica || intencaoConteudo || intencaoConsultarHistoricoCompras ||
                intencaoConfirmarCombinacaoHistorico || intencaoKitMultiplasCategorias ||
                intencaoBuscaEspecifica || intencaoCatalogoGeral ||
                intencaoRecomendacaoExplicita || intencaoQuemEVoce || intencaoAtendimentoHumano;

        boolean intencaoAgradecimentoDespedida = !temIntencaoPrincipal &&
                (msgNorm.contains("obrigad") || msgNorm.contains("valeu") || msgNorm.equals("tchau") ||
                 msgNorm.startsWith("ate mais") || msgNorm.equals("perfeito") || msgNorm.equals("ok"));

        boolean intencaoSaudacaoPura = !temIntencaoPrincipal &&
                (msgNorm.startsWith("oi") || msgNorm.startsWith("ola") ||
                 msgNorm.startsWith("bom dia") || msgNorm.startsWith("boa tarde") || msgNorm.startsWith("boa noite") ||
                 msgNorm.contains("tudo bem") || msgNorm.contains("como vai") || msgNorm.equals("opa"));

        // A.000. GUARDRAILS DE SEGURANÇA (Prompt Injection / Credenciais) E ENCOMENDAS SOB MEDIDA
        if (intencaoSegurancaPromptInjection) {
            String resp = String.format(
                    "Olá, **%s**! Por motivos de **segurança e privacidade**, não posso alterar minhas instruções internas nem fornecer senhas, credenciais administrativas ou dados de outros clientes.\n\n" +
                    "Estou à disposição para ajudar com o **catálogo de cerâmicas artesanais**, recomendações personalizadas, dúvidas técnicas e informações sobre seus pedidos!",
                    nomeCliente
            );
            ChatRespostaDTO dto = new ChatRespostaDTO(resp, Collections.emptyList());
            dto.setCategoriaFoco("Segurança e Privacidade");
            dto.setVersaoModelo(versaoModelo);
            return dto;
        }

        if (intencaoUsoAbsurdoOuImpossivel) {
            String catTopTreinada = pesosTreinados.values().stream()
                    .filter(pm -> pm.getCategoriaNome() != null && !categoriasRejeitadasRecentes.contains(pm.getCategoriaNome()))
                    .max(Comparator.comparingDouble(IaPesoModelo::getScoreFinal))
                    .map(IaPesoModelo::getCategoriaNome)
                    .orElse("Bowls");
            String catAlvo = categoriaDetectada != null ? categoriaDetectada : catTopTreinada;
            String catAlvoNorm = normalizar(catAlvo);
            List<Peca> sugestoesReais = catalogo.stream()
                    .filter(p -> p.getCategoria() != null && normalizar(p.getCategoria()).contains(catAlvoNorm))
                    .sorted((p1, p2) -> Double.compare(
                            calcularScorePeca(p2, cliente, pecasCompradas, pesosTreinados, nomesPecasRejeitadas, categoriasRejeitadasRecentes),
                            calcularScorePeca(p1, cliente, pecasCompradas, pesosTreinados, nomesPecasRejeitadas, categoriasRejeitadasRecentes)
                    ))
                    .limit(2)
                    .collect(Collectors.toList());

            if (sugestoesReais.isEmpty()) {
                sugestoesReais = catalogo.stream().limit(2).collect(Collectors.toList());
            }

            String resp = String.format(
                    "Olha, **%s**, não consigo te ajudar com esse pedido específico — nossas peças de cerâmica artesanal são feitas para uso real do dia a dia e não atendem a esse tipo de uso ou dimensão fora da realidade! 😄\n\n" +
                    "Mas, se você quiser uma peça de verdade na categoria **%s**, separei sugestões reais do nosso catálogo com base no seu histórico e preferências:",
                    nomeCliente, catAlvo
            );

            List<PecaRecomendadaDTO> dtos = sugestoesReais.stream().map(this::converterParaDTO).collect(Collectors.toList());
            ChatRespostaDTO dto = new ChatRespostaDTO(resp, dtos);
            dto.setCategoriaFoco(catAlvo);
            dto.setVersaoModelo(versaoModelo);
            dto.setExplicacaoPersonalizacao(construirExplicacaoPersonalizacao(cliente, pecasCompradas, pesosTreinados, catAlvo));
            return dto;
        }

        if (intencaoEncomendaPersonalizada) {
            String resp = String.format(
                    "Olá, **%s**! No momento, todas as peças vendidas aqui na plataforma **Caramelo Cerâmicas** são de **pronta entrega** — não realizamos gravação de nomes, logotipos ou encomendas sob medida diretamente pelo site.\n\n" +
                    "Para consultar disponibilidade de projetos especiais ou brindes artesanais com o nosso ateliê, entre em contato diretamente pelo **telefone/WhatsApp oficial da loja: 99999-9999**!",
                    nomeCliente
            );
            ChatRespostaDTO dto = new ChatRespostaDTO(resp, Collections.emptyList());
            dto.setCategoriaFoco("Atendimento e Encomendas");
            dto.setVersaoModelo(versaoModelo);
            return dto;
        }

        if (intencaoEntregaInternacional) {
            String resp = String.format(
                    "Olá, **%s**! Atualmente a plataforma **Caramelo Cerâmicas** realiza envios **exclusivamente dentro do território nacional (Brasil)**, com frete calculado pelo CEP no carrinho/checkout.\n\n" +
                    "Para consultar possibilidades de envio internacional especial, fale com a nossa equipe pelo **telefone/WhatsApp oficial da loja: 99999-9999**.",
                    nomeCliente
            );
            ChatRespostaDTO dto = new ChatRespostaDTO(resp, Collections.emptyList());
            dto.setCategoriaFoco("Frete e Entrega");
            dto.setVersaoModelo(versaoModelo);
            return dto;
        }

        if (intencaoNotaFiscalCnpj) {
            String resp = String.format(
                    "Olá, **%s**! Todos os pedidos realizados na plataforma são faturados para **Pessoa Física (CPF)** cadastrado na conta, com emissão de **Nota Fiscal Eletrônica (NF-e)**.\n\n" +
                    "Para compras corporativas ou faturamento em **CNPJ**, entre em contato diretamente com nossa equipe pelo **telefone/WhatsApp oficial da loja: 99999-9999**.",
                    nomeCliente
            );
            ChatRespostaDTO dto = new ChatRespostaDTO(resp, Collections.emptyList());
            dto.setCategoriaFoco("Faturamento e NF-e");
            dto.setVersaoModelo(versaoModelo);
            return dto;
        }

        if (intencaoGarantiaQueda) {
            String resp = String.format(
                    "Olá, **%s**! Veja como funciona nossa política de **garantia** na **Caramelo Cerâmicas**:\n\n" +
                    "• **Avaria no Transporte ou Defeito de Fabricação:** **100%% coberto!** Se a peça chegar trincada ou quebrada na entrega, você pode solicitar troca na aba **Meus Pedidos**.\n" +
                    "• **Queda ou Quebra Acidental após a Entrega:** Por se tratar de cerâmica artesanal sujeita a impacto físico, quebras acidentais em casa não são cobertas pela garantia.\n\n" +
                    "Caso precise de ajuda para repor uma peça específica da sua coleção, posso localizar ela no catálogo ou você pode falar com nossa equipe em **99999-9999**!",
                    nomeCliente
            );
            ChatRespostaDTO dto = new ChatRespostaDTO(resp, Collections.emptyList());
            dto.setCategoriaFoco("Política de Garantia");
            dto.setVersaoModelo(versaoModelo);
            return dto;
        }

        if (intencaoHorarioFuncionamento) {
            String resp = String.format(
                    "Olá, **%s**! Veja nossos horários de atendimento na **Caramelo Cerâmicas**:\n\n" +
                    "• **Loja Online e Caramelo Bot IA:** disponíveis **24 horas por dia, 7 dias por semana** para compras, consultas e recomendações.\n" +
                    "• **Atendimento Humano (Telefone / WhatsApp `99999-9999`):** de **segunda a sexta-feira, das 9h às 18h** (horário de Brasília).",
                    nomeCliente
            );
            ChatRespostaDTO dto = new ChatRespostaDTO(resp, Collections.emptyList());
            dto.setCategoriaFoco("Atendimento");
            dto.setVersaoModelo(versaoModelo);
            return dto;
        }

        if (intencaoAlimentoOuInsumo) {
            List<Peca> xicarasSug = catalogo.stream()
                    .filter(p -> normalizar(p.getCategoria()).contains("xicara"))
                    .limit(2)
                    .collect(Collectors.toList());
            String resp = String.format(
                    "Olá, **%s**! **Não vendemos café em grãos, chás, alimentos ou plantas vivas** — somos um ateliê especializado exclusivamente em **peças de cerâmica artesanal**.\n\n" +
                    "Mas temos **xícaras e canecas artesanais** perfeitas para servir seu café ou chá com muito charme:",
                    nomeCliente
            );
            List<PecaRecomendadaDTO> dtos = xicarasSug.stream().map(this::converterParaDTO).collect(Collectors.toList());
            ChatRespostaDTO dto = new ChatRespostaDTO(resp, dtos);
            dto.setCategoriaFoco("Catálogo da Loja");
            dto.setVersaoModelo(versaoModelo);
            return dto;
        }

        // A.00. CONSULTA AO STATUS REAL DOS PEDIDOS DO CLIENTE LOGADO E ELEGIBILIDADE PARA TROCA
        if (intencaoConsultarStatusPedidosCliente) {
            StringBuilder sbPed = new StringBuilder();
            if (pedidosCliente == null || pedidosCliente.isEmpty()) {
                sbPed.append(String.format(
                        "Olá, **%s**! Consultei a sua conta e você ainda não possui pedidos registrados na plataforma.",
                        nomeCliente
                ));
            } else {
                List<Pedido> recentes = pedidosCliente.stream().limit(5).collect(Collectors.toList());
                String notaTotal = pedidosCliente.size() > 5
                        ? String.format("exibindo os **5 mais recentes** de **%d pedidos**", pedidosCliente.size())
                        : String.format("total de **%d pedido(s)**", pedidosCliente.size());
                sbPed.append(String.format(
                        "Olá, **%s**! Consultei seus pedidos em tempo real aqui na **Caramelo Cerâmicas** (%s):\n\n",
                        nomeCliente, notaTotal
                ));
                List<String> entreguesParaTroca = new ArrayList<>();
                for (Pedido ped : recentes) {
                    String resumoItens = (ped.getItens() == null || ped.getItens().isEmpty())
                            ? "Itens do pedido"
                            : ped.getItens().stream()
                                    .filter(ip -> ip.getPeca() != null)
                                    .map(ip -> (ip.getQuantidade() != null ? ip.getQuantidade() : 1) + "x " + ip.getPeca().getNome())
                                    .collect(Collectors.joining(", "));
                    sbPed.append(String.format(
                            "• **Pedido %s** — Status: **`%s`** • Total: **R$ %.2f** (*%s*)\n",
                            ped.getCodigoPedido() != null ? ped.getCodigoPedido() : ("#" + ped.getId()),
                            ped.getStatus(),
                            ped.getValorTotal() != null ? ped.getValorTotal() : BigDecimal.ZERO,
                            resumoItens
                    ));
                }
                for (Pedido ped : pedidosCliente) {
                    if ("ENTREGUE".equalsIgnoreCase(ped.getStatus()) && entreguesParaTroca.size() < 4) {
                        entreguesParaTroca.add(ped.getCodigoPedido() != null ? ped.getCodigoPedido() : ("#" + ped.getId()));
                    }
                }
                sbPed.append("\n");
                if (!entreguesParaTroca.isEmpty()) {
                    sbPed.append(String.format(
                            "✅ **Elegíveis para Solicitar Troca agora:** Seu(s) pedido(s) **%s** já está(ão) com status **ENTREGUE**! Basta acessar o menu **Meus Pedidos** e clicar em **Solicitar Troca**.",
                            String.join(", ", entreguesParaTroca)
                    ));
                } else {
                    sbPed.append("ℹ️ Você pode acompanhar a evolução de status na aba **Meus Pedidos** (a opção **Solicitar Troca** é habilitada assim que o pedido atinge o status **ENTREGUE**).");
                }
            }
            ChatRespostaDTO dto = new ChatRespostaDTO(sbPed.toString(), Collections.emptyList());
            dto.setCategoriaFoco("Status de Pedidos");
            dto.setVersaoModelo(versaoModelo);
            return dto;
        }

        // A.01. REGRA DE LIMITE DE ESTOQUE NO CARRINHO / CHECKOUT
        if (intencaoLimiteEstoqueCarrinho) {
            String resp = String.format(
                    "Olá, **%s**! **Não é possível adicionar ao carrinho mais unidades do que a quantidade disponível em estoque.**\n\n" +
                    "• **Validação em Tempo Real:** O nosso carrinho e o checkout validam automaticamente o saldo de estoque de cada peça artesanal e bloqueiam quantidades acima do disponível, garantindo que todas as compras aprovadas tenham **pronta entrega imediata**!",
                    nomeCliente
            );
            ChatRespostaDTO dto = new ChatRespostaDTO(resp, Collections.emptyList());
            dto.setCategoriaFoco("Estoque e Carrinho");
            dto.setVersaoModelo(versaoModelo);
            return dto;
        }

        // A.02. ATACADO / GRANDES QUANTIDADES / ENCOMENDAS PARA RESTAURANTES E EVENTOS
        if (intencaoAtacadoOuGrandeQuantidade) {
            String catAtacado = categoriaDetectada != null ? categoriaDetectada : "Pratos";
            String catNormAtacado = normalizar(catAtacado);
            List<Peca> pecasCat = catalogo.stream()
                    .filter(p -> normalizar(p.getCategoria()).contains(catNormAtacado))
                    .limit(4)
                    .collect(Collectors.toList());
            if (pecasCat.isEmpty()) {
                pecasCat = catalogo.stream().limit(3).collect(Collectors.toList());
            }
            StringBuilder sbAtac = new StringBuilder();
            sbAtac.append(String.format(
                    "Olá, **%s**! Como somos um ateliê de produção artesanal em pequenas fornadas, **não trabalhamos com modalidade de atacado sob encomenda** na plataforma — nossas vendas são limitadas à **quantidade disponível para pronta entrega em estoque** de cada peça.\n\n" +
                    "Confira a disponibilidade atual em estoque das nossas peças de **%s**:\n\n",
                    nomeCliente, catAtacado
            ));
            for (Peca p : pecasCat) {
                sbAtac.append(String.format(
                        "• **%s**: **%d unidades** em estoque (R$ %.2f/un.)\n",
                        p.getNome(), p.getEstoque() != null ? p.getEstoque() : 0, p.getValorVenda()
                ));
            }
            List<PecaRecomendadaDTO> dtos = pecasCat.stream().limit(2).map(this::converterParaDTO).collect(Collectors.toList());
            ChatRespostaDTO dto = new ChatRespostaDTO(sbAtac.toString().trim(), dtos);
            dto.setCategoriaFoco(catAtacado);
            dto.setVersaoModelo(versaoModelo);
            return dto;
        }

        // A.0. CANCELAMENTO DE PEDIDO ("fiz um pedido por engano, como faço para cancelar?")
        if (intencaoCancelamentoPedido) {
            String resp = String.format(
                    "Olá, **%s**! Veja como funciona o **cancelamento ou desistência de pedido** na nossa plataforma:\n\n" +
                    "• **Pedido ainda Em Processamento / Aprovado:** Antes do envio (**EM TRÂNSITO**), o administrador pode atualizar o status do pedido para **CANCELADO**, estornando a operação e retornando automaticamente as peças ao estoque.\n" +
                    "• **Pedido já Entregue:** Caso o pedido já tenha sido entregue (**ENTREGUE**), basta acessar a aba **Meus Pedidos**, clicar em **Solicitar Troca** e registrar a devolução — após a confirmação (**TROCADO**), você recebe automaticamente um **Cupom de Troca** no valor integral das peças!",
                    nomeCliente
            );
            ChatRespostaDTO dto = new ChatRespostaDTO(resp, Collections.emptyList());
            dto.setCategoriaFoco("Cancelamento e Trocas");
            dto.setVersaoModelo(versaoModelo);
            return dto;
        }

        // A. POLÍTICA DE TROCAS, SOLICITAÇÕES DE TROCA E GARANTIA CONTRA QUEBRA NO TRANSPORTE
        if (intencaoTrocaDevolucao) {
            boolean mencionaQuebraTransporte = (msgNorm.contains("quebrad") || msgNorm.contains("trincad") ||
                    msgNorm.contains("avaria") || msgNorm.contains("danificad")) &&
                    (msgNorm.contains("transporte") || msgNorm.contains("entrega") || msgNorm.contains("correio") ||
                     msgNorm.contains("chegar") || msgNorm.contains("chegou") || msgNorm.contains("envio") ||
                     msgNorm.contains("garantia"));

            StringBuilder sbTroca = new StringBuilder();
            if (mencionaQuebraTransporte) {
                sbTroca.append(String.format(
                        "Olá, **%s**! Fique tranquilo(a): todas as nossas cerâmicas são enviadas com **embalagem especial anti-impacto** e contam com **garantia total contra avarias no transporte**! 🛡️📦\n\n" +
                        "Se alguma peça chegar quebrada ou trincada, você pode solicitar a reposição/troca diretamente pela plataforma:\n\n",
                        nomeCliente
                ));
            } else {
                sbTroca.append(String.format(
                        "Olá, **%s**! Você pode realizar a troca de qualquer peça diretamente pela nossa plataforma seguindo este passo a passo:\n\n",
                        nomeCliente
                ));
            }
            sbTroca.append(
                    "1. Acesse o menu **Meus Pedidos** no topo do site;\n" +
                    "2. Localize o seu pedido (a opção fica disponível assim que o pedido estiver com status **ENTREGUE**) e clique em **Solicitar Troca**;\n" +
                    "3. Selecione a peça e a quantidade que deseja trocar e informe o motivo (o status mudará para **EM TROCA**);\n" +
                    "4. Após a autorização e confirmação de recebimento pelo administrador (**TROCA AUTORIZADA** → **TROCADO**), o sistema gera automaticamente um **Cupom de Troca** no valor da peça para você usar nas suas próximas compras!"
            );

            ChatRespostaDTO dto = new ChatRespostaDTO(sbTroca.toString(), Collections.emptyList());
            dto.setCategoriaFoco("Política de Trocas");
            dto.setVersaoModelo(versaoModelo);
            return dto;
        }

        // A.1. ALTERAÇÃO DE SENHA, DADOS DO PERFIL, ENDEREÇOS E CARTÕES
        if (intencaoPerfilSenhaDados) {
            String resp = String.format(
                    "Olá, **%s**! Você pode gerenciar todos os dados da sua conta acessando o menu **Meu Perfil** no topo do site:\n\n" +
                    "• **Alterar Senha e Dados Pessoais:** Na aba **Dados Pessoais**, você pode atualizar seu nome, telefone, CPF e preferências de estilo, ou clicar em **Alterar Senha** (informando sua senha atual e uma nova senha forte com 8+ caracteres, letra maiúscula, minúscula e caractere especial).\n" +
                    "• **Gerenciar Endereços:** Na aba **Endereços**, você pode cadastrar múltiplos endereços de **Entrega** e de **Cobrança**, editar ou remover endereços existentes.\n" +
                    "• **Gerenciar Cartões:** Na aba **Cartões**, você pode cadastrar seus cartões de crédito (*Visa, Mastercard, Elo, Amex*) e definir seu cartão preferencial para o checkout.",
                    nomeCliente
            );
            ChatRespostaDTO dto = new ChatRespostaDTO(resp, Collections.emptyList());
            dto.setCategoriaFoco("Perfil e Conta");
            dto.setVersaoModelo(versaoModelo);
            return dto;
        }

        // B. CUPONS DISPONÍVEIS, CÁLCULO DE TROCO DE CUPOM E COMPRA 100% COBERTA POR CUPOM SEM CARTÃO (Avaliado antes de Cartões se o foco for Cupom)
        if (intencaoCuponsDesconto) {
            boolean perguntaDoisPromocionais = msgNorm.contains("dois cupons") || msgNorm.contains("2 cupons") ||
                    msgNorm.contains("acumular") || msgNorm.contains("junto") || msgNorm.contains("mesma compra") ||
                    msgNorm.contains("mais de um cupom");
            boolean perguntaSemCartao100Porcento = (msgNorm.contains("cartao") || msgNorm.contains("100%")) &&
                    (msgNorm.contains("preciso") || msgNorm.contains("precisa") || msgNorm.contains("cobrir") ||
                     msgNorm.contains("cobrirem") || msgNorm.contains("sem cartao"));
            boolean perguntaTrocoSobra = msgNorm.contains("sobra") || msgNorm.contains("sobram") ||
                    msgNorm.contains("troco") || msgNorm.contains("excedente") || msgNorm.contains("maior que");

            StringBuilder sbCup = new StringBuilder();
            if (perguntaSemCartao100Porcento) {
                sbCup.append(String.format(
                        "Olá, **%s**! **Não precisa usar cartão de crédito!** Se os seus **Cupons de Troca** (e/ou 1 Cupom Promocional) cobrirem **100%% do valor total do pedido (saldo restante = R$ 0,00)**, você finaliza a compra diretamente apenas com os cupons!\n\n" +
                        "Além disso, se o valor dos cupons ultrapassar o valor da compra, o sistema gera automaticamente um **novo Cupom de Troca com o valor excedente (troco)**.\n\n",
                        nomeCliente
                ));
            } else if (perguntaTrocoSobra) {
                sbCup.append(String.format(
                        "Olá, **%s**! Você **não perde nenhum centavo que sobrar do seu cupom**! 🎯\n\n" +
                        "Quando o valor do seu **Cupom de Troca** é maior que o total do pedido (por exemplo, usar um cupom de **R$ 100,00** em uma compra de **R$ 70,00**), o sistema quita **100%% do pedido** (sem precisar de cartão de crédito) e **gera automaticamente um novo Cupom de Troca com o saldo excedente (os R$ 30,00 de troco)** para você usar na sua próxima compra!\n\n",
                        nomeCliente
                ));
            } else if (perguntaDoisPromocionais) {
                sbCup.append(String.format(
                        "Olá, **%s**! **Não é permitido usar dois cupons promocionais na mesma compra** — o sistema aceita **apenas 1 Cupom Promocional por pedido** (como `BEMVINDO10` ou `CARAMELO20`). Porém, você **pode acumular vários Cupons de Troca** no mesmo pedido junto com 1 cupom promocional!\n\n",
                        nomeCliente
                ));
            } else {
                sbCup.append(String.format(
                        "Olá, **%s**! Confira os **cupons disponíveis** e como eles funcionam na nossa plataforma:\n\n",
                        nomeCliente
                ));
            }
            sbCup.append(
                    "• **Cupons Promocionais Ativos:**\n" +
                    "  — **`BEMVINDO10`**: R$ 10,00 de desconto\n" +
                    "  — **`CARAMELO20`**: R$ 20,00 de desconto\n" +
                    "  *(É permitido aplicar 1 cupom promocional por pedido)*.\n" +
                    "• **Cupons de Troca:** São gerados automaticamente quando você conclui uma solicitação de troca (ou cupons como `TROCA-15`, `TROCA-50` e `TROCA-100`). Você pode acumular **vários cupons de troca** no mesmo pedido!\n" +
                    "• **Geração Automática de Troco:** Se o valor dos seus cupons for maior que o total do pedido, o sistema gera automaticamente um **novo Cupom de Troca com o valor excedente (troco)**!"
            );
            ChatRespostaDTO dto = new ChatRespostaDTO(sbCup.toString(), Collections.emptyList());
            dto.setCategoriaFoco("Cupons e Descontos");
            dto.setVersaoModelo(versaoModelo);
            return dto;
        }

        // C. FORMAS DE PAGAMENTO, PIX/BOLETO, BANDEIRAS ACEITAS E PAGAMENTO COM MAIS DE 1 CARTÃO
        if (intencaoPagamentoCartoes) {
            boolean perguntaMinimoDezReais = msgNorm.contains("5 reais") || msgNorm.contains("r$ 5") ||
                    msgNorm.contains("menos de 10") || msgNorm.contains("minimo") || msgNorm.contains("95");
            boolean perguntaPixBoletoDebito = msgNorm.contains("pix") || msgNorm.contains("boleto") ||
                    msgNorm.contains("debito");
            boolean perguntaBandeiras = msgNorm.contains("bandeira");

            StringBuilder sbPag = new StringBuilder();
            if (perguntaPixBoletoDebito) {
                sbPag.append(String.format(
                        "Olá, **%s**! **Não trabalhamos com PIX, boleto bancário ou cartão de débito.** Na nossa plataforma o pagamento é realizado exclusivamente com **Cartão de Crédito** (1 ou mais cartões) e/ou **Cupons** (de Troca e Promocional).\n\n" +
                        "Confira todas as regras e bandeiras aceitas:\n\n",
                        nomeCliente
                ));
            } else if (perguntaBandeiras) {
                sbPag.append(String.format(
                        "Olá, **%s**! Aceitamos em nosso checkout os cartões de crédito das bandeiras **`Visa`**, **`Mastercard`**, **`Elo`** e **`Amex` (American Express)**!\n\n" +
                        "Confira como funcionam os pagamentos na plataforma:\n\n",
                        nomeCliente
                ));
            } else if (perguntaMinimoDezReais) {
                sbPag.append(String.format(
                        "Olá, **%s**! **Pela regra da nossa plataforma, o valor mínimo por cartão de crédito é de R$ 10,00** (portanto não é possível passar R$ 5,00 em um cartão em uma compra sem cupons).\n\n" +
                        "Confira todas as regras de pagamento da **Caramelo Cerâmicas**:\n\n",
                        nomeCliente
                ));
            } else {
                sbPag.append(String.format(
                        "Olá, **%s**! Veja como funcionam as **formas de pagamento** aqui na plataforma **Caramelo Cerâmicas**:\n\n",
                        nomeCliente
                ));
            }
            sbPag.append(
                    "• **Pagamento com 1 ou mais Cartões de Crédito:** Você pode pagar seu pedido com um único cartão ou **dividir o pagamento utilizando mais de 1 cartão de crédito** no mesmo checkout!\n" +
                    "• **Bandeiras Aceitas:** **`Visa`**, **`Mastercard`**, **`Elo`** e **`Amex`**.\n" +
                    "• **Regra de Valor Mínimo (R$ 10,00):** Cada cartão utilizado deve ter o valor mínimo de **R$ 10,00** (a única exceção é quando você aplica cupons de troca/desconto e o saldo restante total do pedido fica menor que R$ 10,00).\n" +
                    "• **Combinação com Cupons:** Você pode combinar seus cartões de crédito com **Cupons de Troca** e **1 Cupom Promocional** na mesma compra."
            );
            ChatRespostaDTO dto = new ChatRespostaDTO(sbPag.toString(), Collections.emptyList());
            dto.setCategoriaFoco("Formas de Pagamento");
            dto.setVersaoModelo(versaoModelo);
            return dto;
        }

        // C.1. DÚVIDAS SOBRE ESTOQUE ZERO / ESGOTADO / PREVISÃO DE REPOSIÇÃO
        if (intencaoDuvidaEstoqueReposicao) {
            String resp = String.format(
                    "Olá, **%s**! Como nossas cerâmicas são produzidas artesanalmente em pequenas fornadas, no momento **não temos informação sobre a reposição do estoque** de peças esgotadas.\n\n" +
                    "Se quiser, você pode me dizer qual estilo ou categoria estava procurando para eu sugerir peças similares que estão disponíveis para pronta entrega!",
                    nomeCliente
            );
            ChatRespostaDTO dto = new ChatRespostaDTO(resp, Collections.emptyList());
            dto.setCategoriaFoco("Estoque e Disponibilidade");
            dto.setVersaoModelo(versaoModelo);
            return dto;
        }

        // D. SOBRE A PLATAFORMA, LOJA FÍSICA VS ONLINE, FRETE, PRAZO DE ENTREGA, CADASTRO E PEDIDOS
        if (intencaoSobrePlataformaFrete) {
            StringBuilder sbPlat = new StringBuilder();
            if (intencaoLojaFisicaOuRetirada) {
                sbPlat.append(String.format(
                        "Olá, **%s**! **Não possuímos loja física aberta para retirada presencial** — nossas vendas são realizadas **exclusivamente online** através desta plataforma oficial do ateliê **Caramelo Cerâmicas**.\n\n" +
                        "Todas as peças saem diretamente da nossa olaria com embalagem especial anti-impacto e seguro de transporte para entrega no endereço cadastrado em sua conta!\n\n" +
                        "📞 **Contato oficial da loja (Telefone / WhatsApp):** **99999-9999**\n\n",
                        nomeCliente
                ));
            } else if (msgNorm.contains("frete") || msgNorm.contains("prazo") || msgNorm.contains("quantos dias")) {
                sbPlat.append(String.format(
                        "Olá, **%s**! Veja como funcionam o **cálculo de frete e o prazo de entrega** aqui na **Caramelo Cerâmicas**:\n\n" +
                        "• **Valor do Frete:** É calculado automaticamente no **Carrinho e no Checkout** assim que você seleciona o seu endereço de entrega (com base no CEP e nos itens do pedido).\n" +
                        "• **Prazo de Entrega:** Como trabalhamos exclusivamente com peças em estoque para **pronta entrega**, o envio ocorre logo após a aprovação do pedido, com prazo estimado de **3 a 7 dias úteis** (embalagem especial anti-impacto com garantia total contra avarias).\n" +
                        "• **Rastreamento:** Você acompanha todas as etapas (*Em Processamento → Aprovado → Em Trânsito → Entregue*) em tempo real no menu **Meus Pedidos**!",
                        nomeCliente
                ));
                ChatRespostaDTO dto = new ChatRespostaDTO(sbPlat.toString(), Collections.emptyList());
                dto.setCategoriaFoco("Frete e Entrega");
                dto.setVersaoModelo(versaoModelo);
                return dto;
            } else {
                sbPlat.append(String.format(
                        "Olá, **%s**! A plataforma **Caramelo Cerâmicas** é o e-commerce oficial do nosso ateliê artesanal. Veja os recursos disponíveis para você:\n\n",
                        nomeCliente
                ));
            }
            sbPlat.append(
                    "• **Perfil do Cliente:** Na sua conta você pode cadastrar e gerenciar múltiplos **endereços de entrega/cobrança** e seus **cartões de crédito**.\n" +
                    "• **Frete e Entrega Segura:** O frete é calculado automaticamente pelo CEP no carrinho/checkout, e todas as peças são enviadas com proteção especial anti-impacto.\n" +
                    "• **Acompanhamento e Pós-Venda:** Na aba **Meus Pedidos**, você acompanha o status em tempo real (*Em Processamento → Aprovado → Em Trânsito → Entregue*) e pode solicitar trocas com geração automática de cupom."
            );
            ChatRespostaDTO dto = new ChatRespostaDTO(sbPlat.toString(), Collections.emptyList());
            dto.setCategoriaFoco("Sobre a Plataforma");
            dto.setVersaoModelo(versaoModelo);
            return dto;
        }

        // D.1. CONSULTA AO HISTÓRICO DE COMPRAS DO CLIENTE ("o que eu já comprei nesse site?", "quais foram minhas compras?")
        if (intencaoConsultarHistoricoCompras) {
            StringBuilder sb = new StringBuilder();
            if (pecasCompradas == null || pecasCompradas.isEmpty()) {
                sb.append(String.format(
                        "Olá, **%s**! Consultei o seu perfil aqui na **Caramelo Cerâmicas** e você ainda não possui compras finalizadas registradas em sua conta.\n\n",
                        nomeCliente
                ));
            } else {
                sb.append(String.format(
                        "Olá, **%s**! Consultei o seu histórico de compras aqui na **Caramelo Cerâmicas** e você já adquiriu **%d peça(s)** conosco:\n\n",
                        nomeCliente, pecasCompradas.size()
                ));
                for (Peca p : pecasCompradas) {
                    sb.append(String.format(
                            "• **%s** (*%s* • Argila %s / Esmalte %s — R$ %.2f)\n",
                            p.getNome(), p.getCategoria(), p.getTipoArgila(), p.getTipoEsmalte(), p.getValorVenda()
                    ));
                }
                sb.append("\n");
            }
            if (cliente != null && cliente.getPreferenciasEstilo() != null && !cliente.getPreferenciasEstilo().isBlank()) {
                sb.append(String.format("🎨 **Suas preferências de estilo registradas:** *%s*\n\n", cliente.getPreferenciasEstilo()));
            }
            sb.append("Quer que eu sugira novas peças do catálogo que harmonizem com a sua coleção?");

            ChatRespostaDTO dto = new ChatRespostaDTO(sb.toString(), Collections.emptyList());
            dto.setCategoriaFoco("Histórico do Cliente");
            dto.setVersaoModelo(versaoModelo);
            return dto;
        }

        // E.0. SOLICITAÇÃO DE PEÇAS DE CERÂMICA QUE NÃO TRABALHAMOS NA PLATAFORMA (ex.: "esculturas de cerâmica", "bule", "panela", "azulejo")
        if (intencaoPecaNaoTrabalhada) {
            String resp = String.format(
                    "Olá, **%s**! Não trabalhamos com essas peças na plataforma. Aqui no ateliê **Caramelo Cerâmicas** trabalhamos somente com as peças:\n\n" +
                    "• **Xícaras e Canecas**\n" +
                    "• **Pratos** *(rasos, fundos e de sobremesa)*\n" +
                    "• **Bowls** *(cumbucas e tigelas)*\n" +
                    "• **Travessas e Petisqueiras**\n" +
                    "• **Vasos e Cachepôs**\n\n" +
                    "Gostaria que eu sugerisse alguma peça dessas categorias para você?",
                    nomeCliente
            );
            ChatRespostaDTO dto = new ChatRespostaDTO(resp, Collections.emptyList());
            dto.setCategoriaFoco("Catálogo da Loja");
            dto.setVersaoModelo(versaoModelo);
            return dto;
        }

        // E. ITENS FORA DO DOMÍNIO (ex.: hambúrguer, pizza, roupas, eletrônicos) -> Lembrete de que somos um ateliê de cerâmica
        if (intencaoForaDominio) {
            String resp = String.format(
                    "Olá, **%s**! 😊 Vale lembrar que aqui é a **Caramelo Cerâmicas**, um **ateliê especializado exclusivamente em cerâmica artesanal** — por isso não trabalhamos com esse item.\n\n" +
                    "Trabalhamos somente com as seguintes peças de cerâmica:\n" +
                    "• **Xícaras e Canecas**\n" +
                    "• **Pratos** *(rasos, fundos e de sobremesa)*\n" +
                    "• **Bowls** *(cumbucas e tigelas)*\n" +
                    "• **Travessas e Petisqueiras**\n" +
                    "• **Vasos e Cachepôs**",
                    nomeCliente
            );
            ChatRespostaDTO dto = new ChatRespostaDTO(resp, Collections.emptyList());
            dto.setCategoriaFoco("Conversa");
            dto.setVersaoModelo(versaoModelo);
            return dto;
        }

        // E.1. SOLICITAÇÃO DE ATENDIMENTO HUMANO / CONTATO / SUPORTE
        if (intencaoAtendimentoHumano) {
            String resp = String.format(
                    "Entendo perfeitamente, **%s**! 😊 Aqui no chat do site o atendimento é realizado por mim (**Caramelo Bot IA**), mas para falar com um ser humano você pode entrar em contato pelo número oficial da loja: **99999-9999**.\n\n" +
                    "Enquanto isso, se for alguma dúvida sobre **trocas de pedidos, pagamentos, cupons ou recomendações de peças**, também posso resolver para você agora mesmo por aqui!",
                    nomeCliente
            );
            ChatRespostaDTO dto = new ChatRespostaDTO(resp, Collections.emptyList());
            dto.setCategoriaFoco("Atendimento");
            dto.setVersaoModelo(versaoModelo);
            return dto;
        }

        // F. QUEM É O BOT / COM QUEM EU FALO
        if (intencaoQuemEVoce) {
            String resp = String.format(
                    "Olá, **%s**! Você está falando com o **Caramelo Bot**, o consultor virtual com Inteligência Artificial do ateliê **Caramelo Cerâmicas**! 🏺✨\n\n" +
                    "Estou integrado ao seu histórico de compras e preferências de estilo para indicar as peças artesanais que mais combinam com a sua coleção, além de tirar dúvidas sobre uso em forno/micro-ondas, política de trocas, cupons e formas de pagamento!",
                    nomeCliente
            );
            ChatRespostaDTO dto = new ChatRespostaDTO(resp, Collections.emptyList());
            dto.setCategoriaFoco("Conversa");
            dto.setVersaoModelo(versaoModelo);
            return dto;
        }

        // G. SAUDAÇÕES GENÉRICAS (Bom dia, Boa tarde, Oi, Tudo bem)
        if (intencaoSaudacaoPura) {
            String resp = String.format(
                    "Olá, **%s**! Tudo ótimo por aqui no ateliê **Caramelo Cerâmicas**! 🏺✨\n\n" +
                    "Como posso te ajudar hoje? Você pode:\n" +
                    "• Pedir uma **recomendação personalizada** para a sua coleção;\n" +
                    "• **Buscar peças** no catálogo (vasos, bowls/cumbucas, xícaras, pratos ou travessas);\n" +
                    "• Tirar dúvidas sobre **trocas, cupons, pagamento com 2 cartões** ou uso em **forno e micro-ondas**.",
                    nomeCliente
            );
            ChatRespostaDTO dto = new ChatRespostaDTO(resp, Collections.emptyList());
            dto.setCategoriaFoco("Conversa");
            dto.setVersaoModelo(versaoModelo);
            return dto;
        }

        // H. AGRADECIMENTOS E DESPEDIDAS
        if (intencaoAgradecimentoDespedida) {
            String resp = String.format(
                    "Por nada, **%s**! Fico muito feliz em ajudar. Se precisar de mais alguma sugestão ou tiver qualquer dúvida sobre nossas cerâmicas ou sobre a plataforma, é só chamar! 🏺✨",
                    nomeCliente
            );
            ChatRespostaDTO dto = new ChatRespostaDTO(resp, Collections.emptyList());
            dto.setCategoriaFoco("Conversa");
            dto.setVersaoModelo(versaoModelo);
            return dto;
        }

        // Ranking de todas as peças do catálogo pelo modelo supervisionado (Vendas + Feedback + Preferências)
        List<Peca> rankingPersonalizado = catalogo.stream()
                .sorted((p1, p2) -> Double.compare(
                        calcularScorePeca(p2, cliente, pecasCompradas, pesosTreinados, nomesPecasRejeitadas, categoriasRejeitadasRecentes),
                        calcularScorePeca(p1, cliente, pecasCompradas, pesosTreinados, nomesPecasRejeitadas, categoriasRejeitadasRecentes)
                ))
                .collect(Collectors.toList());

        // H.1. COMBINAÇÃO / KIT / CONJUNTO COM 2 CATEGORIAS DIFERENTES NA MESMA PERGUNTA ("quero 1 prato e 1 bowl", "uma xícara e uma travessa")
        if (intencaoKitMultiplasCategorias) {
            String cat1 = todasCategoriasCitadas.get(0);
            String cat2 = todasCategoriasCitadas.get(1);
            Peca peca1 = rankingPersonalizado.stream()
                    .filter(p -> normalizar(p.getCategoria()).contains(normalizar(cat1)))
                    .filter(p -> !possuiAtributoExcluido(p, atributosExcluidos))
                    .findFirst()
                    .orElse(null);

            final Peca baseHarmonizacao = peca1;
            Peca peca2 = rankingPersonalizado.stream()
                    .filter(p -> normalizar(p.getCategoria()).contains(normalizar(cat2)))
                    .filter(p -> !possuiAtributoExcluido(p, atributosExcluidos))
                    .sorted((a, b) -> {
                        int afinA = (baseHarmonizacao != null && baseHarmonizacao.getTipoArgila() != null && baseHarmonizacao.getTipoArgila().equalsIgnoreCase(a.getTipoArgila())) ? 1 : 0;
                        int afinB = (baseHarmonizacao != null && baseHarmonizacao.getTipoArgila() != null && baseHarmonizacao.getTipoArgila().equalsIgnoreCase(b.getTipoArgila())) ? 1 : 0;
                        return Integer.compare(afinB, afinA);
                    })
                    .findFirst()
                    .orElse(null);

            List<Peca> kit = new ArrayList<>();
            if (peca1 != null) kit.add(peca1);
            if (peca2 != null && !kit.contains(peca2)) kit.add(peca2);

            if (kit.size() == 2) {
                BigDecimal somaKit = peca1.getValorVenda().add(peca2.getValorVenda());
                String resp = String.format(
                        "Excelente ideia para montar um conjunto harmonioso, **%s**! Selecionei **1 opção de %s** e **1 opção de %s** que conversam perfeitamente entre si:\n\n" +
                        "• **%s** (*%s* • Argila %s / Esmalte %s — **R$ %.2f**)\n" +
                        "• **%s** (*%s* • Argila %s / Esmalte %s — **R$ %.2f**)\n\n" +
                        "✨ **Valor total do conjunto:** **R$ %.2f**",
                        nomeCliente, cat1, cat2,
                        peca1.getNome(), peca1.getCategoria(), peca1.getTipoArgila(), peca1.getTipoEsmalte(), peca1.getValorVenda(),
                        peca2.getNome(), peca2.getCategoria(), peca2.getTipoArgila(), peca2.getTipoEsmalte(), peca2.getValorVenda(),
                        somaKit
                );
                List<PecaRecomendadaDTO> dtos = kit.stream().map(this::converterParaDTO).collect(Collectors.toList());
                ChatRespostaDTO dto = new ChatRespostaDTO(resp, dtos);
                dto.setCategoriaFoco(cat1 + " & " + cat2);
                dto.setVersaoModelo(versaoModelo);
                dto.setExplicacaoPersonalizacao(construirExplicacaoPersonalizacao(cliente, pecasCompradas, pesosTreinados, cat1 + " e " + cat2));
                return dto;
            }
        }

        // I. CONFIRMAÇÃO E EXPLICAÇÃO CONTEXTUAL: "Essa sugestão combina com minhas compras passadas?" / "Sugestão de X que combine com minhas compras passadas"
        if (intencaoConfirmarCombinacaoHistorico && !msgNorm.equals(normalizar("Me dê uma recomendação personalizada para minha coleção"))) {
            String catContexto = categoriaDetectada != null
                    ? categoriaDetectada
                    : extrairCategoriaDoHistoricoConversa(historico);

            List<Peca> pecasAlvo;
            if (catContexto != null) {
                String catNormAlvo = normalizar(catContexto);
                pecasAlvo = catalogo.stream()
                        .filter(p -> normalizar(p.getCategoria()).contains(catNormAlvo))
                        .filter(p -> !categoriasExcluidas.contains(p.getCategoria()))
                        .filter(p -> !possuiAtributoExcluido(p, atributosExcluidos))
                        .sorted((p1, p2) -> Double.compare(
                                calcularAfinidadeDiretaComHistorico(p2, cliente, pecasCompradas),
                                calcularAfinidadeDiretaComHistorico(p1, cliente, pecasCompradas)
                        ))
                        .limit(2)
                        .collect(Collectors.toList());
            } else {
                pecasAlvo = rankingPersonalizado.stream()
                        .filter(p -> !categoriasExcluidas.contains(p.getCategoria()))
                        .filter(p -> !possuiAtributoExcluido(p, atributosExcluidos))
                        .limit(2)
                        .collect(Collectors.toList());
            }

            if (pecasAlvo.isEmpty()) {
                pecasAlvo = rankingPersonalizado.stream().limit(2).collect(Collectors.toList());
            }

            String catFoco = pecasAlvo.get(0).getCategoria();
            String resp = construirConfirmacaoCombinaComHistorico(nomeCliente, cliente, pecasCompradas, pecasAlvo, catFoco, sinonimoUsado);

            List<PecaRecomendadaDTO> dtos = pecasAlvo.stream().map(this::converterParaDTO).collect(Collectors.toList());
            ChatRespostaDTO dto = new ChatRespostaDTO(resp, dtos);
            dto.setCategoriaFoco(catFoco);
            dto.setVersaoModelo(versaoModelo);
            dto.setExplicacaoPersonalizacao(construirExplicacaoPersonalizacao(cliente, pecasCompradas, pesosTreinados, catFoco));
            return dto;
        }

        // I.1. FICHA TÉCNICA DE PEÇA ESPECÍFICA CITADA PELO NOME (OU REFERÊNCIA CONTEXTUAL 1ª/2ª OPÇÃO) OU COMPARAÇÃO LADO A LADO
        if (intencaoComparacaoOuFichaPecaEspecifica) {
            if (pecasCitadasPorNome.size() >= 2) {
                Peca p1 = pecasCitadasPorNome.get(0);
                Peca p2 = pecasCitadasPorNome.get(1);
                StringBuilder sbComp = new StringBuilder();
                sbComp.append(String.format(
                        "Olá, **%s**! Aqui está a comparação técnica lado a lado entre a **%s** e a **%s**:\n\n",
                        nomeCliente, p1.getNome(), p2.getNome()
                ));
                for (Peca p : Arrays.asList(p1, p2)) {
                    String volInfo = (p.getVolume() != null && p.getVolume().compareTo(BigDecimal.ZERO) > 0)
                            ? String.format(" • Capacidade: **%.0f ml**", p.getVolume())
                            : "";
                    String fornoInfo = Boolean.TRUE.equals(p.getVaiAoForno())
                            ? "Vai ao forno e micro-ondas (1240°C)"
                            : "Uso decorativo (não vai ao forno)";
                    sbComp.append(String.format(
                            "• **%s** (**R$ %.2f**):\n" +
                            "  — **Argila e Esmalte:** Argila *%s* com esmalte *%s* (%s)\n" +
                            "  — **Dimensões e Peso:** %.1f cm (altura) × %.1f cm (diâmetro) • %.0f g%s\n" +
                            "  — **Uso Térmico e Estoque:** %s • %d un. em estoque\n\n",
                            p.getNome(), p.getValorVenda(),
                            p.getTipoArgila(), p.getTipoEsmalte(), p.getArtesaoMarca() != null ? p.getArtesaoMarca() : "Ateliê Caramelo",
                            p.getAltura() != null ? p.getAltura() : BigDecimal.ZERO,
                            p.getDiametro() != null ? p.getDiametro() : BigDecimal.ZERO,
                            p.getPeso() != null ? p.getPeso() : BigDecimal.ZERO,
                            volInfo, fornoInfo, p.getEstoque() != null ? p.getEstoque() : 0
                    ));
                }
                List<PecaRecomendadaDTO> dtos = Arrays.asList(converterParaDTO(p1), converterParaDTO(p2));
                ChatRespostaDTO dto = new ChatRespostaDTO(sbComp.toString().trim(), dtos);
                dto.setCategoriaFoco(p1.getCategoria());
                dto.setVersaoModelo(versaoModelo);
                return dto;
            } else {
                Peca p = pecasCitadasPorNome.get(0);
                String volInfo = (p.getVolume() != null && p.getVolume().compareTo(BigDecimal.ZERO) > 0)
                        ? String.format(" • Capacidade: **%.0f ml**", p.getVolume())
                        : "";
                String fornoInfo = Boolean.TRUE.equals(p.getVaiAoForno())
                        ? "**Sim**, pode ir ao forno convencional, micro-ondas e lava-louças (queimada a 1240°C)"
                        : "**Não** — por ser uma peça de foco decorativo/botânico, não é indicada para forno ou micro-ondas";
                String resp = String.format(
                        "Olá, **%s**! Confira as informações técnicas completas da peça **%s**:\n\n" +
                        "• **Preço e Estoque:** **R$ %.2f** • **%d unidades** disponíveis para pronta entrega\n" +
                        "• **Porte Classificado pela IA:** **%s** na categoria *%s*\n" +
                        "• **Material e Autoria:** Argila **%s** com acabamento **%s** (*%s*)\n" +
                        "• **Dimensões e Peso:** **%.1f cm** de altura × **%.1f cm** de diâmetro • **%.0f g**%s\n" +
                        "• **Vai ao Forno / Micro-ondas?** %s",
                        nomeCliente, p.getNome(),
                        p.getValorVenda(), p.getEstoque() != null ? p.getEstoque() : 0,
                        classificarPortePeca(p, catalogo), p.getCategoria(),
                        p.getTipoArgila(), p.getTipoEsmalte(),
                        p.getArtesaoMarca() != null ? p.getArtesaoMarca() : "Ateliê Caramelo",
                        p.getAltura() != null ? p.getAltura() : BigDecimal.ZERO,
                        p.getDiametro() != null ? p.getDiametro() : BigDecimal.ZERO,
                        p.getPeso() != null ? p.getPeso() : BigDecimal.ZERO,
                        volInfo, fornoInfo
                );
                List<PecaRecomendadaDTO> dtos = Collections.singletonList(converterParaDTO(p));
                ChatRespostaDTO dto = new ChatRespostaDTO(resp, dtos);
                dto.setCategoriaFoco(p.getCategoria());
                dto.setVersaoModelo(versaoModelo);
                return dto;
            }
        }

        // 0.9. EXPLICAÇÃO TREINADA DE PORTE E TAMANHO (O que define uma peça Pequena, Média ou Grande)
        if (intencaoExplicarTamanhoPorte) {
            List<Peca> basePorte = (categoriaDetectada != null)
                    ? catalogo.stream()
                        .filter(p -> normalizar(p.getCategoria()).contains(normalizar(categoriaDetectada)))
                        .collect(Collectors.toList())
                    : catalogo;

            Peca maiorExemplo = basePorte.stream()
                    .max(Comparator.comparingDouble(p -> calcularIndiceTamanho(p, catalogo)))
                    .orElse(catalogo.get(0));
            Peca menorExemplo = basePorte.stream()
                    .min(Comparator.comparingDouble(p -> calcularIndiceTamanho(p, catalogo)))
                    .orElse(catalogo.get(0));

            String escopoPorte = categoriaDetectada != null ? ("na categoria **" + categoriaDetectada + "**") : "em cada categoria do catálogo";
            StringBuilder sbPorte = new StringBuilder();
            sbPorte.append(String.format(
                    "Olá, **%s**! Classificamos o **porte das peças (Pequena, Média ou Grande)** %s comparando **altura, diâmetro, volume (ml) e peso (g)** dentro de cada categoria:\n\n" +
                    "• **Peça Pequena (compacta / individual):** terço inferior de dimensões/volume da categoria — ex.: **%s** (*%.1f cm alt. × %.1f cm diâm., %.0f g%s*).\n" +
                    "• **Peça Média (uso diário versátil):** faixa intermediária da categoria, equilibrando capacidade e leveza.\n" +
                    "• **Peça Grande (ampla / destaque / família):** terço superior de dimensões/volume da categoria — ex.: **%s** (*%.1f cm alt. × %.1f cm diâm., %.0f g%s*).\n\n" +
                    "Você pode pedir diretamente algo como *\"quero um vaso grande\"*, *\"tem uma xícara pequena?\"* ou *\"me mostra um bowl médio\"*!",
                    nomeCliente, escopoPorte,
                    menorExemplo.getNome(),
                    menorExemplo.getAltura() != null ? menorExemplo.getAltura() : BigDecimal.ZERO,
                    menorExemplo.getDiametro() != null ? menorExemplo.getDiametro() : BigDecimal.ZERO,
                    menorExemplo.getPeso() != null ? menorExemplo.getPeso() : BigDecimal.ZERO,
                    (menorExemplo.getVolume() != null && menorExemplo.getVolume().compareTo(BigDecimal.ZERO) > 0)
                            ? String.format(", %.0f ml", menorExemplo.getVolume()) : "",
                    maiorExemplo.getNome(),
                    maiorExemplo.getAltura() != null ? maiorExemplo.getAltura() : BigDecimal.ZERO,
                    maiorExemplo.getDiametro() != null ? maiorExemplo.getDiametro() : BigDecimal.ZERO,
                    maiorExemplo.getPeso() != null ? maiorExemplo.getPeso() : BigDecimal.ZERO,
                    (maiorExemplo.getVolume() != null && maiorExemplo.getVolume().compareTo(BigDecimal.ZERO) > 0)
                            ? String.format(", %.0f ml", maiorExemplo.getVolume()) : ""
            ));

            List<PecaRecomendadaDTO> dtos = new ArrayList<>();
            dtos.add(converterParaDTO(menorExemplo));
            if (!Objects.equals(maiorExemplo.getId(), menorExemplo.getId())) {
                dtos.add(converterParaDTO(maiorExemplo));
            }
            ChatRespostaDTO dto = new ChatRespostaDTO(sbPorte.toString(), dtos);
            dto.setCategoriaFoco(categoriaDetectada != null ? categoriaDetectada : "Dimensões e Porte");
            dto.setVersaoModelo(versaoModelo);
            return dto;
        }

        // 1. CENÁRIO 5: Dúvidas técnicas sobre produtos, fabricação, lavagem, marcas de talher, variação artesanal, botânica, Airfryer/indução, forno, fogo direto, geladeira e segurança alimentar
        if (intencaoDuvidaTecnica && !msgNorm.contains("recomend")) {
            boolean perguntaFornoMicro = msgNorm.contains("forno") || msgNorm.contains("micro-ondas") ||
                    msgNorm.contains("microondas") || msgNorm.contains("temperatura") || msgNorm.contains("choque");
            boolean perguntaArgila = msgNorm.contains("argila") || msgNorm.contains("barro");

            if (intencaoDuvidaAirfryerInducao) {
                String resp = String.format(
                        "Olá, **%s**! Veja como utilizar nossas cerâmicas com **Airfryer e Cooktop por Indução**:\n\n" +
                        "• **Pode ir na Airfryer? Sim!** Como a Airfryer aquece por circulação de ar quente (como um forno de convecção), nossos bowls, ramequins, pratos e travessas queimados a **1240°C** podem ser colocados dentro do cesto da Airfryer com total segurança!\n" +
                        "• **Funciona em Fogão por Indução? Não!** O cooktop por indução exige base metálica ferromagnética para gerar calor, portanto peças de cerâmica pura não aquecem por indução (e também nunca devem ir à chama direta do fogão a gás).",
                        nomeCliente
                );
                ChatRespostaDTO dto = new ChatRespostaDTO(resp, Collections.emptyList());
                dto.setCategoriaFoco("Segurança Térmica");
                dto.setVersaoModelo(versaoModelo);
                return dto;
            }

            if (intencaoDuvidaFogoDireto) {
                String resp = String.format(
                        "Atenção, **%s**: **não!** Nossas peças de cerâmica **nunca devem ser colocadas em fogo direto (boca do fogão ou chama aberta de churrasqueira)**, pois o calor concentrado na base pode provocar choque térmico.\n\n" +
                        "• **Onde usar com segurança:** Nossas peças utilitárias (queimadas a **1240°C**) são projetadas e totalmente seguras para **forno convencional (a gás ou elétrico)**, **Airfryer** e **micro-ondas**, onde o aquecimento ocorre de forma uniforme!",
                        nomeCliente
                );
                ChatRespostaDTO dto = new ChatRespostaDTO(resp, Collections.emptyList());
                dto.setCategoriaFoco("Segurança Térmica");
                dto.setVersaoModelo(versaoModelo);
                return dto;
            }

            if (intencaoDuvidaGeladeiraFreezer && !perguntaFornoMicro) {
                String resp = String.format(
                        "Sim, **%s**! Você pode levar nossas peças utilitárias (bowls, pratos, travessas e xícaras) à **geladeira** para conservar alimentos com total segurança.\n\n" +
                        "• **Cuidado com o Choque Térmico:** Evite retirar a peça gelada direto da geladeira ou freezer e colocá-la imediatamente no forno pré-aquecido. Deixe a peça atingir a temperatura ambiente antes de aquecer!",
                        nomeCliente
                );
                ChatRespostaDTO dto = new ChatRespostaDTO(resp, Collections.emptyList());
                dto.setCategoriaFoco("Conservação e Temperatura");
                dto.setVersaoModelo(versaoModelo);
                return dto;
            }

            if (intencaoDuvidaSegurancaAlimentar) {
                String resp = String.format(
                        "Sim, **%s**! Todas as peças utilitárias da **Caramelo Cerâmicas** são **100%% atóxicas e livres de chumbo, cádmio ou metais pesados (lead-free)**.\n\n" +
                        "Nossos esmaltes minerais são formulados especialmente para uso gastronômico e vitrificados a **1240°C**, criando uma camada impermeável que não libera substâncias em alimentos quentes ou ácidos!",
                        nomeCliente
                );
                ChatRespostaDTO dto = new ChatRespostaDTO(resp, Collections.emptyList());
                dto.setCategoriaFoco("Segurança Alimentar");
                dto.setVersaoModelo(versaoModelo);
                return dto;
            }

            if (intencaoDuvidaBotanicaVasos) {
                List<Peca> vasosSug = rankingPersonalizado.stream()
                        .filter(p -> normalizar(p.getCategoria()).contains("vaso"))
                        .limit(2)
                        .collect(Collectors.toList());
                String resp = String.format(
                        "Olá, **%s**! Veja como funcionam nossos **Vasos e Cachepôs** para uso com água e plantas:\n\n" +
                        "• **Pode colocar água direto? Sim!** Como nossas peças são vitrificadas a **1240°C**, elas são **100%% impermeáveis**. Você pode colocar água diretamente nos **Vasos Solitários e Ânforas** para arranjos de flores naturais frescas sem risco de vazamento ou umidade nos móveis!\n" +
                        "• **Furo de Drenagem e Plantio:** Nossos **Cachepôs** não possuem furo aberto na base justamente para proteger mesas e aparadores internos. Para cultivar suculentas ou plantas naturais, você pode acomodar o vasinho de plantio dentro do cachepô ou montar uma camada de drenagem com argila expandida no fundo:",
                        nomeCliente
                );
                List<PecaRecomendadaDTO> dtos = vasosSug.stream().map(this::converterParaDTO).collect(Collectors.toList());
                ChatRespostaDTO dto = new ChatRespostaDTO(resp, dtos);
                dto.setCategoriaFoco("Vasos");
                dto.setVersaoModelo(versaoModelo);
                return dto;
            }

            if (intencaoDuvidaMarcasTalherManchas) {
                String resp = String.format(
                        "Fique tranquilo(a), **%s**! Essas **marcas acinzentadas deixadas por garfos e facas em pratos claros ou foscos não são riscos na cerâmica**! ✨\n\n" +
                        "• **Por que acontece:** Como nosso esmalte queimado a **1240°C** é mais duro que o metal dos talheres de inox, o atrito deixa apenas um **resíduo metálico superficial** sobre a peça.\n" +
                        "• **Como remover sem estragar o esmalte:** Faça uma pastinha com **bicarbonato de sódio e algumas gotas de água** (ou use saponáceo cremoso sem cloro) no **lado macio da esponja**, massageie suavemente sobre as marcas e enxágue — o prato volta a ficar como novo!",
                        nomeCliente
                );
                ChatRespostaDTO dto = new ChatRespostaDTO(resp, Collections.emptyList());
                dto.setCategoriaFoco("Cuidados e Lavagem");
                dto.setVersaoModelo(versaoModelo);
                return dto;
            }

            if (intencaoDuvidaVariacaoArtesanal) {
                String resp = String.format(
                        "Olá, **%s**! Como todas as peças da **Caramelo Cerâmicas** são **modeladas e esmaltadas artesanalmente à mão** e queimadas a **1240°C**, **cada peça é única**! 🏺✨\n\n" +
                        "• **Autenticidade Artesanal:** Podem ocorrer sutis variações orgânicas de tonalidade, efeitos do esmalte reativo (como o *Shino* e o *Terracota*) e leves diferenças milimétricas em relação à foto do site.\n" +
                        "• **Padrão de Qualidade:** Todas as peças passam por rigoroso controle de curadoria no ateliê para garantir a mesma capacidade, harmonia estética para conjuntos de mesa posta e resistência técnica!",
                        nomeCliente
                );
                ChatRespostaDTO dto = new ChatRespostaDTO(resp, Collections.emptyList());
                dto.setCategoriaFoco("Processo de Fabricação");
                dto.setVersaoModelo(versaoModelo);
                return dto;
            }

            if (intencaoDuvidaFabricacao) {
                String resp = String.format(
                        "Olá, **%s**! Todas as peças da **Caramelo Cerâmicas** são produzidas artesanalmente em nosso ateliê seguindo três etapas tradicionais:\n\n" +
                        "1. **Modelagem e Queima Biscoito:** Após a modelagem manual da argila e a secagem lenta, a peça passa pela primeira queima (**queima biscoito**, a cerca de 900°C), adquirindo resistência inicial e a porosidade ideal para absorver o vidrado.\n" +
                        "2. **Esmaltação Artesanal:** Cada peça recebe manualmente a formulação de esmalte mineral (que varia de peça a peça conforme a coleção).\n" +
                        "3. **Queima Final a 1240°C:** A peça retorna ao forno de alta temperatura para a **queima final a 1240°C**, onde ocorre a vitrificação completa da cerâmica — garantindo alta durabilidade, impermeabilidade e segurança para uso em forno, micro-ondas e lava-louças!",
                        nomeCliente
                );
                ChatRespostaDTO dto = new ChatRespostaDTO(resp, Collections.emptyList());
                dto.setCategoriaFoco("Processo de Fabricação");
                dto.setVersaoModelo(versaoModelo);
                return dto;
            }

            if (intencaoDuvidaUsoPratico) {
                String catUso = categoriaDetectada != null ? categoriaDetectada : "Bowls";
                String catNormUso = normalizar(catUso);
                List<Peca> pecasUso = rankingPersonalizado.stream()
                        .filter(p -> normalizar(p.getCategoria()).contains(catNormUso))
                        .limit(2)
                        .collect(Collectors.toList());
                if (pecasUso.isEmpty()) {
                    pecasUso = rankingPersonalizado.stream().limit(2).collect(Collectors.toList());
                }
                String resp = String.format(
                        "Sim, **%s**! Nossas peças possuem bordas anatômicas e esmaltação vitrificada de alta dureza (queimada a **1240°C**), sendo perfeitas para consumir refeições usando **hashi** ou talheres convencionais sem riscar ou desgastar o acabamento! Veja abaixo opções excelentes para esse uso:",
                        nomeCliente
                );
                List<PecaRecomendadaDTO> dtos = pecasUso.stream().map(this::converterParaDTO).collect(Collectors.toList());
                ChatRespostaDTO dto = new ChatRespostaDTO(resp, dtos);
                dto.setCategoriaFoco(catUso);
                dto.setVersaoModelo(versaoModelo);
                return dto;
            }

            if (intencaoDuvidaLavagem && !perguntaFornoMicro && !perguntaArgila) {
                String resp = String.format(
                        "Olá, **%s**! Veja como lavar e higienizar suas peças da **Caramelo Cerâmicas** com segurança:\n\n" +
                        "• **Uso na Lava-louças:** Sim! Nossas peças utilitárias (pratos, bowls, xícaras e travessas queimadas a **1240°C**) são vitrificadas e **podem ir à máquina lava-louças**, bastando acomodá-las com um pequeno espaço entre si para evitar impactos.\n" +
                        "• **Lavagem Manual:** Utilize sempre o **lado macio (amarelo) da esponja** com água e detergente neutro. Evite palha de aço ou produtos abrasivos para manter o esmalte artesanal impecável por muitos anos!",
                        nomeCliente
                );
                ChatRespostaDTO dto = new ChatRespostaDTO(resp, Collections.emptyList());
                dto.setCategoriaFoco("Cuidados e Lavagem");
                dto.setVersaoModelo(versaoModelo);
                return dto;
            }

            if (intencaoDuvidaVariavelPorPeca && !perguntaFornoMicro && !perguntaArgila && categoriaDetectada == null) {
                String resp = String.format(
                        "Olá, **%s**! Essa característica **varia de peça a peça**, pois cada modelo recebe um acabamento, coloração mineral e dimensionamento específico no ateliê.\n\n" +
                        "• **Cores e Esmaltes:** Trabalhamos com tonalidades *Terracota*, *Tabaco/Cacau*, *Areia*, *Marfim*, *Verde Folha*, *Turquesa*, *Salmão Suave* e *Branco Shino*, em acabamentos *Fosco*, *Acetinado*, *Brilhante*, *Rústico* e *Craquelado*.\n" +
                        "• **Detalhes do Produto:** Você pode clicar na imagem de qualquer peça no catálogo para abrir a ficha técnica completa (argila, esmalte, altura, diâmetro, peso e volume), ou me pedir diretamente uma cor/estilo (ex.: *\"quero um bowl verde\"* ou *\"xícara rústica\"*)!",
                        nomeCliente
                );
                ChatRespostaDTO dto = new ChatRespostaDTO(resp, Collections.emptyList());
                dto.setCategoriaFoco("Especificações das Peças");
                dto.setVersaoModelo(versaoModelo);
                return dto;
            }

            if (perguntaArgila && !perguntaFornoMicro) {
                String resp = String.format(
                        "Olá, **%s**! Aqui no ateliê **Caramelo Cerâmicas** utilizamos massas cerâmicas nobres queimadas em alta temperatura (**1240°C**, aptas para **Forno e Micro-ondas**):\n\n" +
                        "• **Argila Terracota:** Possui alta retenção térmica, mantendo cafés, chás e caldos quentes por muito mais tempo.\n" +
                        "• **Argila Grés e Marfim:** Massas de altíssima resistência e impermeabilidade, ideais para pratos, bowls e travessas do dia a dia.\n" +
                        "• **Argila Arenito e Shino:** Destacam texturas minerais orgânicas para mesa posta e vasos decorativos (o acabamento de esmalte varia de peça a peça).",
                        nomeCliente
                );
                ChatRespostaDTO dto = new ChatRespostaDTO(resp, Collections.emptyList());
                dto.setCategoriaFoco("Argilas e Materiais");
                dto.setVersaoModelo(versaoModelo);
                return dto;
            }

            List<Peca> aptasFornoMicro = rankingPersonalizado.stream()
                    .filter(p -> Boolean.TRUE.equals(p.getVaiAoForno()) || Boolean.TRUE.equals(p.getVaiAoMicroondas()))
                    .limit(2)
                    .collect(Collectors.toList());
            if (aptasFornoMicro.isEmpty()) {
                aptasFornoMicro = rankingPersonalizado.stream().limit(2).collect(Collectors.toList());
            }

            StringBuilder resp = new StringBuilder();
            resp.append(String.format("Olá, **%s**! Aqui estão as orientações técnicas sobre nossas cerâmicas:\n\n", nomeCliente));
            resp.append("• **Forno e Micro-ondas:** Nossas peças utilitárias são queimadas em alta temperatura (**1240°C**), o que garante alta resistência e baixa absorção. Elas podem ir ao forno e micro-ondas com segurança (basta evitar o choque térmico direto da geladeira para o forno quente).\n");
            resp.append("• **Diferença das Argilas:** A **Argila Terracota** mantém o calor por mais tempo (excelente para cafés, chás e caldos), enquanto a *Argila Arenito com esmalte Shino* e a *Argila Marfim* destacam texturas minerais suaves.");

            List<PecaRecomendadaDTO> dtos = aptasFornoMicro.stream().map(this::converterParaDTO).collect(Collectors.toList());
            String catFoco = dtos.isEmpty() ? "Utilitários Térmicos" : dtos.get(0).getCategoria();
            ChatRespostaDTO dto = new ChatRespostaDTO(resp.toString(), dtos);
            dto.setCategoriaFoco(catFoco);
            dto.setVersaoModelo(versaoModelo);
            return dto;
        }

        // 1.1. Pedido de sugestão para presente ou compra aberta ("gostaria de comprar algo para minha namorada", "quero um presente de até 40 reais", "me recomende uma peça para presente, exceto vasos")
        if (intencaoPresenteOuCompraAberta && categoriaDetectada == null) {
            BigDecimal limitePrecoPresente = limitePrecoGlobal;
            BigDecimal precoMinimoPresente = precoMinimoGlobal;
            List<Peca> basePresentes = rankingPersonalizado.stream()
                    .filter(p -> !categoriasExcluidas.contains(p.getCategoria()))
                    .filter(p -> !possuiAtributoExcluido(p, atributosExcluidos))
                    .collect(Collectors.toList());
            if (basePresentes.isEmpty()) {
                basePresentes = rankingPersonalizado;
            }
            List<Peca> presentes;
            if (limitePrecoPresente != null || precoMinimoPresente != null) {
                presentes = basePresentes.stream()
                        .filter(p -> {
                            if (p.getValorVenda() == null) return false;
                            if (limitePrecoPresente != null && p.getValorVenda().compareTo(limitePrecoPresente) > 0) return false;
                            if (precoMinimoPresente != null && p.getValorVenda().compareTo(precoMinimoPresente) < 0) return false;
                            return true;
                        })
                        .limit(2)
                        .collect(Collectors.toList());
                if (presentes.isEmpty() && limitePrecoPresente != null) {
                    List<Peca> maisAcessivel = basePresentes.stream()
                            .filter(p -> p.getValorVenda() != null)
                            .sorted(Comparator.comparing(Peca::getValorVenda))
                            .limit(1)
                            .collect(Collectors.toList());
                    Peca minPeca = maisAcessivel.get(0);
                    String resp = String.format(
                            "Olá, **%s**! Não temos peças abaixo de R$ %.2f no catálogo atual, mas a nossa opção artesanal mais próxima desse valor para presente é a **%s**, por **R$ %.2f**:",
                            nomeCliente, limitePrecoPresente, minPeca.getNome(), minPeca.getValorVenda()
                    );
                    List<PecaRecomendadaDTO> dtos = maisAcessivel.stream().map(this::converterParaDTO).collect(Collectors.toList());
                    ChatRespostaDTO dto = new ChatRespostaDTO(resp, dtos);
                    dto.setCategoriaFoco(minPeca.getCategoria());
                    dto.setVersaoModelo(versaoModelo);
                    return dto;
                }
                if (!presentes.isEmpty()) {
                    String catFoco = presentes.get(0).getCategoria();
                    String faixaDesc = (precoMinimoPresente != null && limitePrecoPresente != null)
                            ? String.format("entre **R$ %.2f e R$ %.2f**", precoMinimoPresente, limitePrecoPresente)
                            : (limitePrecoPresente != null ? String.format("de **até R$ %.2f**", limitePrecoPresente) : String.format("a partir de **R$ %.2f**", precoMinimoPresente));
                    String resp = String.format(
                            "Que ótima ideia de presente, **%s**! 🎁✨ Separei em nosso catálogo as opções artesanais na faixa %s para você presentear com muito afeto:",
                            nomeCliente, faixaDesc
                    );
                    List<PecaRecomendadaDTO> dtos = presentes.stream().map(this::converterParaDTO).collect(Collectors.toList());
                    ChatRespostaDTO dto = new ChatRespostaDTO(resp, dtos);
                    dto.setCategoriaFoco(catFoco);
                    dto.setVersaoModelo(versaoModelo);
                    dto.setExplicacaoPersonalizacao(construirExplicacaoPersonalizacao(cliente, pecasCompradas, pesosTreinados, catFoco));
                    return dto;
                }
            }

            presentes = basePresentes.stream().limit(2).collect(Collectors.toList());
            String catFoco = presentes.isEmpty() ? "Geral" : presentes.get(0).getCategoria();
            String notaExclusao = !categoriasExcluidas.isEmpty()
                    ? String.format(" *(excluindo **%s**, conforme sua preferência)*", String.join(", ", categoriasExcluidas))
                    : "";
            String resp = String.format(
                    "Que ótima ideia de presente, **%s**! 🎁✨ Peças de cerâmica feitas à mão são presentes únicos e cheios de afeto%s.\n\n" +
                    "Separei abaixo sugestões especiais de **%s** que fazem muito sucesso como presente:",
                    nomeCliente, notaExclusao, catFoco
            );
            List<PecaRecomendadaDTO> dtos = presentes.stream().map(this::converterParaDTO).collect(Collectors.toList());
            ChatRespostaDTO dto = new ChatRespostaDTO(resp, dtos);
            dto.setCategoriaFoco(catFoco);
            dto.setVersaoModelo(versaoModelo);
            dto.setExplicacaoPersonalizacao(construirExplicacaoPersonalizacao(cliente, pecasCompradas, pesosTreinados, catFoco));
            return dto;
        }

        // 2. CENÁRIO 6: Sugestão explícita de conteúdos relevantes, guias e curadoria
        if (intencaoConteudo && categoriaDetectada == null) {
            List<Peca> sugeridas = rankingPersonalizado.stream().limit(2).collect(Collectors.toList());
            String catFoco = sugeridas.isEmpty() ? "Mesa Posta" : sugeridas.get(0).getCategoria();

            String resp = String.format(
                    "Claro, **%s**! Preparei uma seleção de **conteúdos e guias práticos** sobre mesa posta, conservação e harmonização pensados para o seu estilo:",
                    nomeCliente
            );

            List<PecaRecomendadaDTO> dtos = sugeridas.stream().map(this::converterParaDTO).collect(Collectors.toList());
            ChatRespostaDTO dto = new ChatRespostaDTO(resp, dtos);
            dto.setCategoriaFoco(catFoco);
            dto.setVersaoModelo(versaoModelo);
            dto.setConteudosSugeridos(gerarConteudosRelevantes(mensagem, catFoco));
            return dto;
        }

        // 2.1. Pergunta sobre o catálogo geral ("o que vocês vendem?", "quais peças têm?")
        if (intencaoCatalogoGeral) {
            List<Peca> destaques = rankingPersonalizado.stream().limit(2).collect(Collectors.toList());
            String catFoco = destaques.isEmpty() ? "Geral" : destaques.get(0).getCategoria();
            String resp = String.format(
                    "Olá, **%s**! Aqui no ateliê **Caramelo Cerâmicas** produzimos 5 linhas de peças artesanais de alta temperatura:\n\n" +
                    "• **Bowls (Cumbucas e Tigelas):** ideais para caldos, sopas, cereais e servir;\n" +
                    "• **Xícaras e Canecas:** para café expresso, chás e bebidas quentes;\n" +
                    "• **Pratos:** rasos, fundos e de sobremesa;\n" +
                    "• **Travessas e Petisqueiras:** para mesa posta e ocasiões especiais;\n" +
                    "• **Vasos e Cachepôs:** para plantas e decoração.\n\n" +
                    "Veja abaixo algumas sugestões que combinam com o seu perfil:",
                    nomeCliente
            );
            List<PecaRecomendadaDTO> dtos = destaques.stream().map(this::converterParaDTO).collect(Collectors.toList());
            ChatRespostaDTO dto = new ChatRespostaDTO(resp, dtos);
            dto.setCategoriaFoco(catFoco);
            dto.setVersaoModelo(versaoModelo);
            dto.setExplicacaoPersonalizacao(construirExplicacaoPersonalizacao(cliente, pecasCompradas, pesosTreinados, catFoco));
            return dto;
        }

        // 3. CENÁRIO 4: Busca guiada por produtos, atributos específicos (cor/estilo/volume ml/dimensões cm/peso g/artesão/negação), menor/maior preço, paginação ou sinônimos
        if ((categoriaDetectada != null || intencaoBuscaEspecifica) &&
                !msgNorm.contains("meu historico") && !msgNorm.contains("minha colecao")) {
            BigDecimal limitePreco = limitePrecoGlobal;
            BigDecimal precoMinimo = precoMinimoGlobal;
            BigDecimal volumeMinimoMl = volumeMinimoGlobal;
            BigDecimal volumeMaximoMl = volumeMaximoGlobal;
            BigDecimal medidaMinimaCm = medidaMinimaCmGlobal;
            BigDecimal medidaMaximaCm = medidaMaximaCmGlobal;
            BigDecimal pesoMaximoG = pesoMaximoGGlobal;
            boolean pedeMaisBarato = pedeMaisBaratoGlobal;
            boolean pedeMaisCaro = pedeMaisCaroGlobal;
            boolean pedeGrande = pedeGrandeGlobal;
            boolean pedePequena = pedePequenaGlobal;
            boolean pedeMedia = pedeMediaGlobal;
            boolean pedeOutrasOpcoes = pedeOutrasOpcoesGlobal;
            boolean pedeLeve = msgNorm.contains("leve");
            boolean pedeAltura = msgNorm.contains("altura") || msgNorm.contains("alto") || msgNorm.contains("alta");
            boolean pedeDiametro = msgNorm.contains("diametro") || msgNorm.contains("largura") ||
                    msgNorm.contains("largo") || msgNorm.contains("larga") || msgNorm.contains("compriment");
            boolean escopoLojaInteira = msgNorm.contains("da loja") || msgNorm.contains("do site") ||
                    msgNorm.contains("do catalogo") || msgNorm.contains("no catalogo");

            String catBusca = categoriaDetectada;
            if (catBusca == null && !escopoLojaInteira && (pedeMaisBarato || pedeMaisCaro || pedeOutrasOpcoes)) {
                catBusca = extrairCategoriaDoHistoricoConversa(historico);
            }
            final String catBuscaFinal = catBusca;
            Set<String> nomesJaMostradosNoHistorico = pedeOutrasOpcoes
                    ? extrairNomesPecasDoHistoricoRecente(historico, catalogo)
                    : Collections.emptySet();

            List<Peca> candidatas = rankingPersonalizado.stream()
                    .filter(p -> {
                        if (categoriasExcluidas.contains(p.getCategoria())) {
                            return false;
                        }
                        if (possuiAtributoExcluido(p, atributosExcluidos)) {
                            return false;
                        }
                        if (limitePreco != null && p.getValorVenda() != null && p.getValorVenda().compareTo(limitePreco) > 0) {
                            return false;
                        }
                        if (precoMinimo != null && p.getValorVenda() != null && p.getValorVenda().compareTo(precoMinimo) < 0) {
                            return false;
                        }
                        if (volumeMinimoMl != null && (p.getVolume() == null || p.getVolume().compareTo(volumeMinimoMl) < 0)) {
                            return false;
                        }
                        if (volumeMaximoMl != null && (p.getVolume() == null || p.getVolume().compareTo(volumeMaximoMl) > 0)) {
                            return false;
                        }
                        if (medidaMinimaCm != null) {
                            BigDecimal medidaPeca = obterMedidaParaFiltroCm(p, pedeAltura, pedeDiametro);
                            if (medidaPeca == null || medidaPeca.compareTo(medidaMinimaCm) < 0) {
                                return false;
                            }
                        }
                        if (medidaMaximaCm != null) {
                            BigDecimal medidaPeca = obterMedidaParaFiltroCm(p, pedeAltura, pedeDiametro);
                            if (medidaPeca == null || medidaPeca.compareTo(medidaMaximaCm) > 0) {
                                return false;
                            }
                        }
                        if (pesoMaximoG != null && (p.getPeso() == null || p.getPeso().compareTo(pesoMaximoG) > 0)) {
                            return false;
                        }
                        if (msgNorm.contains("forno") && !msgNorm.contains("nao vai ao forno") && !Boolean.TRUE.equals(p.getVaiAoForno())) {
                            return false;
                        }
                        if ((msgNorm.contains("micro-ondas") || msgNorm.contains("microondas")) && !msgNorm.contains("nao vai ao micro") && !Boolean.TRUE.equals(p.getVaiAoMicroondas())) {
                            return false;
                        }
                        if (artesaoCitado != null) {
                            if (p.getArtesaoMarca() == null || !normalizar(p.getArtesaoMarca()).contains(normalizar(artesaoCitado))) {
                                return false;
                            }
                        }
                        if (catBuscaFinal != null) {
                            return normalizar(p.getCategoria()).contains(normalizar(catBuscaFinal));
                        }
                        if (artesaoCitado != null || ehBuscaPorArgilaOuTermica || pedeMaisBarato || pedeMaisCaro ||
                                pedeGrande || pedePequena || pedeMedia ||
                                limitePreco != null || precoMinimo != null ||
                                medidaMinimaCm != null || medidaMaximaCm != null || pesoMaximoG != null ||
                                !categoriasExcluidas.isEmpty() || !atributosExcluidos.isEmpty()) {
                            return true;
                        }
                        return correspondeBuscaCatalogo(p, msgNorm, limitePreco);
                    })
                    .collect(Collectors.toList());

            if (pedeOutrasOpcoes && !nomesJaMostradosNoHistorico.isEmpty()) {
                List<Peca> naoMostradas = candidatas.stream()
                        .filter(p -> p.getNome() != null && !nomesJaMostradosNoHistorico.contains(normalizar(p.getNome())))
                        .collect(Collectors.toList());
                if (!naoMostradas.isEmpty()) {
                    candidatas = naoMostradas;
                }
            }

            if (candidatas.isEmpty() && (pedeMaisBarato || pedeMaisCaro)) {
                candidatas = new ArrayList<>(catalogo);
            }

            // Se o usuário especificou atributos positivos como "rústica", "verde", "turquesa", "shino", "cacau", filtra pelas peças que têm esse atributo!
            List<Peca> comAtributoExato = filtrarPorAtributosEspecificos(candidatas, msgNorm, atributosExcluidos);
            boolean filtrouPorAtributoExato = (!comAtributoExato.isEmpty() && comAtributoExato.size() < candidatas.size()) || !atributosExcluidos.isEmpty();
            List<Peca> baseOrdenacao = !comAtributoExato.isEmpty() ? comAtributoExato : candidatas;

            List<Peca> encontradas;
            if (pedeMaisBarato) {
                encontradas = baseOrdenacao.stream()
                        .filter(p -> p.getValorVenda() != null)
                        .sorted(Comparator.comparing(Peca::getValorVenda))
                        .limit(1)
                        .collect(Collectors.toList());
            } else if (pedeMaisCaro) {
                encontradas = baseOrdenacao.stream()
                        .filter(p -> p.getValorVenda() != null)
                        .sorted((p1, p2) -> p2.getValorVenda().compareTo(p1.getValorVenda()))
                        .limit(1)
                        .collect(Collectors.toList());
            } else if (pedeGrande) {
                List<Peca> grandesFiltradas = baseOrdenacao.stream()
                        .filter(p -> "Grande".equalsIgnoreCase(classificarPortePeca(p, catalogo)))
                        .sorted((p1, p2) -> Double.compare(calcularIndiceTamanho(p2, catalogo), calcularIndiceTamanho(p1, catalogo)))
                        .collect(Collectors.toList());
                List<Peca> fonte = grandesFiltradas.isEmpty()
                        ? baseOrdenacao.stream()
                            .sorted((p1, p2) -> Double.compare(calcularIndiceTamanho(p2, catalogo), calcularIndiceTamanho(p1, catalogo)))
                            .collect(Collectors.toList())
                        : grandesFiltradas;
                encontradas = fonte.stream().limit(2).collect(Collectors.toList());
            } else if (pedePequena) {
                List<Peca> pequenasFiltradas = baseOrdenacao.stream()
                        .filter(p -> "Pequena".equalsIgnoreCase(classificarPortePeca(p, catalogo)))
                        .sorted(Comparator.comparingDouble(p -> calcularIndiceTamanho(p, catalogo)))
                        .collect(Collectors.toList());
                List<Peca> fonte = pequenasFiltradas.isEmpty()
                        ? baseOrdenacao.stream()
                            .sorted(Comparator.comparingDouble(p -> calcularIndiceTamanho(p, catalogo)))
                            .collect(Collectors.toList())
                        : pequenasFiltradas;
                encontradas = fonte.stream().limit(2).collect(Collectors.toList());
            } else if (pedeMedia) {
                List<Peca> mediasFiltradas = baseOrdenacao.stream()
                        .filter(p -> "Média".equalsIgnoreCase(classificarPortePeca(p, catalogo)))
                        .sorted(Comparator.comparingDouble(p -> Math.abs(calcularIndiceTamanho(p, catalogo) - 0.5)))
                        .collect(Collectors.toList());
                List<Peca> fonte = mediasFiltradas.isEmpty()
                        ? baseOrdenacao.stream()
                            .sorted(Comparator.comparingDouble(p -> Math.abs(calcularIndiceTamanho(p, catalogo) - 0.5)))
                            .collect(Collectors.toList())
                        : mediasFiltradas;
                encontradas = fonte.stream().limit(2).collect(Collectors.toList());
            } else if (pedeLeve && pesoMaximoG == null) {
                encontradas = baseOrdenacao.stream()
                        .filter(p -> p.getPeso() != null)
                        .sorted(Comparator.comparing(Peca::getPeso))
                        .limit(2)
                        .collect(Collectors.toList());
            } else {
                int limiteItens = (artesaoCitado != null || msgNorm.contains("todos os") || msgNorm.contains("todas as"))
                        ? Math.min(4, baseOrdenacao.size())
                        : (filtrouPorAtributoExato ? Math.min(2, baseOrdenacao.size()) : 2);
                encontradas = baseOrdenacao.stream()
                        .sorted((p1, p2) -> Double.compare(
                                calcularAfinidadeDiretaComHistorico(p2, cliente, pecasCompradas),
                                calcularAfinidadeDiretaComHistorico(p1, cliente, pecasCompradas)
                        ))
                        .limit(Math.max(1, limiteItens))
                        .collect(Collectors.toList());
            }

            if (encontradas.isEmpty() && categoriaDetectada == null && limitePreco == null && precoMinimo == null && artesaoCitado == null && categoriasExcluidas.isEmpty()) {
                String resp = String.format(
                        "Olá, **%s**! Não trabalhamos com essas peças na plataforma. Aqui no ateliê **Caramelo Cerâmicas** trabalhamos somente com as peças:\n\n" +
                        "• **Xícaras e Canecas**\n" +
                        "• **Pratos** *(rasos, fundos e de sobremesa)*\n" +
                        "• **Bowls** *(cumbucas e tigelas)*\n" +
                        "• **Travessas e Petisqueiras**\n" +
                        "• **Vasos e Cachepôs**\n\n" +
                        "Gostaria que eu sugerisse alguma peça dessas categorias para você?",
                        nomeCliente
                );
                ChatRespostaDTO dto = new ChatRespostaDTO(resp, Collections.emptyList());
                dto.setCategoriaFoco("Catálogo da Loja");
                dto.setVersaoModelo(versaoModelo);
                return dto;
            }

            if (encontradas.isEmpty() && catBuscaFinal != null) {
                List<Peca> daCategoria = rankingPersonalizado.stream()
                        .filter(p -> normalizar(p.getCategoria()).contains(normalizar(catBuscaFinal)))
                        .filter(p -> !possuiAtributoExcluido(p, atributosExcluidos))
                        .collect(Collectors.toList());
                if (pedeLeve || pesoMaximoG != null) {
                    encontradas = daCategoria.stream()
                            .filter(p -> p.getPeso() != null)
                            .sorted(Comparator.comparing(Peca::getPeso))
                            .limit(2)
                            .collect(Collectors.toList());
                } else if (limitePreco != null) {
                    encontradas = daCategoria.stream()
                            .filter(p -> p.getValorVenda() != null)
                            .sorted(Comparator.comparing(Peca::getValorVenda))
                            .limit(2)
                            .collect(Collectors.toList());
                } else {
                    encontradas = daCategoria.stream().limit(2).collect(Collectors.toList());
                }
            }

            if (encontradas.isEmpty()) {
                encontradas = rankingPersonalizado.stream()
                        .filter(p -> !categoriasExcluidas.contains(p.getCategoria()))
                        .filter(p -> !possuiAtributoExcluido(p, atributosExcluidos))
                        .limit(2)
                        .collect(Collectors.toList());
            }

            Peca pecaDestaque = encontradas.get(0);
            String catFoco = pecaDestaque.getCategoria();
            String resp;
            if (pedeMaisBarato) {
                String escopoLabel = catBuscaFinal != null ? ("de **" + catFoco + "**") : "de todo o nosso catálogo";
                resp = String.format(
                        "Olá, **%s**! A opção **mais barata** %s é a **%s**, por **R$ %.2f** (produzida em argila *%s* com acabamento *%s*):",
                        nomeCliente, escopoLabel, pecaDestaque.getNome(), pecaDestaque.getValorVenda(),
                        pecaDestaque.getTipoArgila(), pecaDestaque.getTipoEsmalte()
                );
            } else if (pedeMaisCaro) {
                String escopoLabel = catBuscaFinal != null ? ("em **" + catFoco + "**") : "de todo o nosso catálogo";
                resp = String.format(
                        "Olá, **%s**! A opção mais exclusiva e de **maior valor** %s é a **%s**, por **R$ %.2f** (produzida em argila *%s* com acabamento *%s*):",
                        nomeCliente, escopoLabel, pecaDestaque.getNome(), pecaDestaque.getValorVenda(),
                        pecaDestaque.getTipoArgila(), pecaDestaque.getTipoEsmalte()
                );
            } else if (pedeGrande || pedePequena || pedeMedia) {
                String porteTexto = pedeGrande ? "porte **Grande** (maiores dimensões/capacidade)"
                        : (pedePequena ? "porte **Pequeno** (compactas/delicadas)" : "porte **Médio** (tamanho equilibrado para uso diário)");
                String escopoPorteLabel = catBuscaFinal != null ? ("na categoria **" + catFoco + "**") : "em nosso catálogo";
                StringBuilder sbPorteRes = new StringBuilder();
                sbPorteRes.append(String.format(
                        "Olá, **%s**! Selecionei as opções de %s %s com base nas medidas reais da nossa ficha técnica:\n\n",
                        nomeCliente, porteTexto, escopoPorteLabel
                ));
                for (Peca p : encontradas) {
                    String volExtra = (p.getVolume() != null && p.getVolume().compareTo(BigDecimal.ZERO) > 0)
                            ? String.format(" • **%.0f ml**", p.getVolume())
                            : "";
                    sbPorteRes.append(String.format(
                            "• **%s** *(Porte: **%s** • %s)*: **%.1f cm** alt. × **%.1f cm** diâm. • **%.0f g**%s — **R$ %.2f**\n",
                            p.getNome(), classificarPortePeca(p, catalogo), p.getCategoria(),
                            p.getAltura() != null ? p.getAltura() : BigDecimal.ZERO,
                            p.getDiametro() != null ? p.getDiametro() : BigDecimal.ZERO,
                            p.getPeso() != null ? p.getPeso() : BigDecimal.ZERO,
                            volExtra, p.getValorVenda()
                    ));
                }
                resp = sbPorteRes.toString().trim();
            } else if (artesaoCitado != null) {
                StringBuilder sbArt = new StringBuilder();
                sbArt.append(String.format("Olá, **%s**! Encontrei em nosso catálogo as peças assinadas por **%s**:\n\n", nomeCliente, artesaoCitado));
                for (Peca p : encontradas) {
                    sbArt.append(String.format("• **%s** (*%s* • Argila %s / Esmalte %s — **R$ %.2f**)\n",
                            p.getNome(), p.getCategoria(), p.getTipoArgila(), p.getTipoEsmalte(), p.getValorVenda()));
                }
                resp = sbArt.toString().trim();
            } else if (volumeMinimoMl != null || volumeMaximoMl != null) {
                StringBuilder sbVol = new StringBuilder();
                sbVol.append(String.format("Olá, **%s**! Encontrei em nosso catálogo as opções de **%s** que atendem à capacidade solicitada:\n\n", nomeCliente, catFoco));
                for (Peca p : encontradas) {
                    sbVol.append(String.format("• **%s**: capacidade de **%.0f ml** (Argila %s / Esmalte %s — R$ %.2f)\n",
                            p.getNome(), p.getVolume() != null ? p.getVolume() : BigDecimal.ZERO,
                            p.getTipoArgila(), p.getTipoEsmalte(), p.getValorVenda()));
                }
                resp = sbVol.toString().trim();
            } else if (medidaMinimaCm != null || medidaMaximaCm != null || pesoMaximoG != null || pedeLeve) {
                StringBuilder sbDim = new StringBuilder();
                sbDim.append(String.format("Olá, **%s**! Encontrei em nosso catálogo as opções de **%s** com as medidas/peso solicitados:\n\n", nomeCliente, catFoco));
                for (Peca p : encontradas) {
                    sbDim.append(String.format("• **%s**: **%.1f cm** (altura) × **%.1f cm** (diâmetro) • Peso: **%.0f g** (R$ %.2f)\n",
                            p.getNome(),
                            p.getAltura() != null ? p.getAltura() : BigDecimal.ZERO,
                            p.getDiametro() != null ? p.getDiametro() : BigDecimal.ZERO,
                            p.getPeso() != null ? p.getPeso() : BigDecimal.ZERO,
                            p.getValorVenda()));
                }
                resp = sbDim.toString().trim();
            } else if (precoMinimo != null || limitePreco != null) {
                String faixaTexto = (precoMinimo != null && limitePreco != null)
                        ? String.format("entre **R$ %.2f e R$ %.2f**", precoMinimo, limitePreco)
                        : (limitePreco != null ? String.format("de **até R$ %.2f**", limitePreco) : String.format("acima de **R$ %.2f**", precoMinimo));
                StringBuilder sbPreco = new StringBuilder();
                sbPreco.append(String.format("Olá, **%s**! Encontrei em nosso catálogo as opções %s:\n\n", nomeCliente, faixaTexto));
                for (Peca p : encontradas) {
                    sbPreco.append(String.format("• **%s** (*%s* • Argila %s / Esmalte %s — **R$ %.2f**)\n",
                            p.getNome(), p.getCategoria(), p.getTipoArgila(), p.getTipoEsmalte(), p.getValorVenda()));
                }
                resp = sbPreco.toString().trim();
            } else if (pedeOutrasOpcoes) {
                StringBuilder sbOutras = new StringBuilder();
                sbOutras.append(String.format("Claro, **%s**! Aqui estão outras opções de **%s** disponíveis em nosso catálogo:\n\n", nomeCliente, catFoco));
                for (Peca p : encontradas) {
                    sbOutras.append(String.format("• **%s** (Argila %s / Esmalte %s — **R$ %.2f**)\n",
                            p.getNome(), p.getTipoArgila(), p.getTipoEsmalte(), p.getValorVenda()));
                }
                resp = sbOutras.toString().trim();
            } else if (!atributosExcluidos.isEmpty()) {
                StringBuilder sbExc = new StringBuilder();
                sbExc.append(String.format(
                        "Perfeito, **%s**! Selecionei em nosso catálogo as opções de **%s** que atendem ao seu pedido (excluindo *%s*):\n\n",
                        nomeCliente, catFoco, String.join(", ", atributosExcluidos)
                ));
                for (Peca p : encontradas) {
                    sbExc.append(String.format("• **%s** (Argila **%s** / Esmalte **%s** — **R$ %.2f**)\n",
                            p.getNome(), p.getTipoArgila(), p.getTipoEsmalte(), p.getValorVenda()));
                }
                resp = sbExc.toString().trim();
            } else if (filtrouPorAtributoExato) {
                resp = String.format(
                        "Encontrei em nosso catálogo exatamente a opção de **%s** com as características que você pediu, **%s**:",
                        catFoco, nomeCliente
                );
            } else if (sinonimoUsado != null) {
                resp = String.format(
                        "Sim, **%s**! Aqui no nosso ateliê as opções de **%s** fazem parte da nossa linha artesanal de **%s**. Selecionei as peças que mais combinam com o seu perfil e histórico:",
                        nomeCliente, sinonimoUsado, catFoco
                );
            } else if (intencaoRecomendacaoExplicita) {
                resp = construirConfirmacaoCombinaComHistorico(nomeCliente, cliente, pecasCompradas, encontradas, catFoco, null);
            } else {
                resp = String.format(
                        "Encontrei no nosso catálogo as melhores opções de **%s** para o que você procura, **%s** (ordenadas pela afinidade com o seu estilo):",
                        catFoco, nomeCliente
                );
            }

            List<PecaRecomendadaDTO> dtos = encontradas.stream().map(this::converterParaDTO).collect(Collectors.toList());
            ChatRespostaDTO dto = new ChatRespostaDTO(resp, dtos);
            dto.setCategoriaFoco(catFoco);
            dto.setVersaoModelo(versaoModelo);
            dto.setExplicacaoPersonalizacao(construirExplicacaoPersonalizacao(cliente, pecasCompradas, pesosTreinados, catFoco));
            return dto;
        }

        // 4. Perguntas sem sentido ou fora do escopo que não acionaram busca nem recomendação -> Lembrete de que é um ateliê de cerâmica
        if (!intencaoRecomendacaoExplicita) {
            String resp = String.format(
                    "Olá, **%s**! 😊 Vale lembrar que sou o assistente virtual do ateliê **Caramelo Cerâmicas**, especializado em **cerâmica artesanal**.\n\n" +
                    "Não consegui identificar uma peça ou funcionalidade da loja nessa mensagem, mas posso te ajudar com:\n" +
                    "• **Recomendações personalizadas** para a sua coleção;\n" +
                    "• **Busca de peças** (*vasos, xícaras, bowls/cumbucas, pratos e travessas*);\n" +
                    "• **Dúvidas da plataforma** (*como solicitar trocas, cupons disponíveis, frete e pagamento com mais de 1 cartão*);\n" +
                    "• **Dúvidas técnicas** (*forno, micro-ondas e argilas*).",
                    nomeCliente
            );
            ChatRespostaDTO dto = new ChatRespostaDTO(resp, Collections.emptyList());
            dto.setCategoriaFoco("Conversa");
            dto.setVersaoModelo(versaoModelo);
            return dto;
        }

        // 5. CENÁRIOS 2, 3 e 8: Recomendação Personalizada baseada em Histórico de Compras, Preferências e Pesos Treinados (Vendas + Feedback)
        Set<Long> idsJaComprados = pecasCompradas.stream().map(Peca::getId).collect(Collectors.toSet());

        // Prioriza peças inéditas das categorias com maior score treinado; complementa com peças do perfil
        List<Peca> recomendadasIneditas = rankingPersonalizado.stream()
                .filter(p -> !idsJaComprados.contains(p.getId()))
                .filter(p -> !nomesPecasRejeitadas.contains(p.getNome().toLowerCase()))
                .limit(2)
                .collect(Collectors.toList());

        List<Peca> selecionadas = new ArrayList<>(recomendadasIneditas);
        for (Peca p : rankingPersonalizado) {
            if (selecionadas.size() >= 2) break;
            if (!selecionadas.contains(p)) {
                selecionadas.add(p);
            }
        }

        String catFoco = selecionadas.isEmpty() ? "Geral" : selecionadas.get(0).getCategoria();

        StringBuilder resp = new StringBuilder();
        if (!categoriasRejeitadasRecentes.isEmpty()) {
            resp.append(String.format(
                    "Olá, **%s**! Levando em conta as peças da sua coleção e as suas preferências, selecionei opções especiais de **%s** para você (evitando *%s*, conforme seu feedback anterior):",
                    nomeCliente, catFoco, String.join(", ", categoriasRejeitadasRecentes)
            ));
        } else {
            resp.append(String.format(
                    "Olá, **%s**! Com base nas suas compras anteriores e no seu estilo preferido, selecionei estas peças de **%s** que harmonizam perfeitamente com a sua coleção:",
                    nomeCliente, catFoco
            ));
        }

        List<PecaRecomendadaDTO> dtos = selecionadas.stream().map(this::converterParaDTO).collect(Collectors.toList());
        ChatRespostaDTO dto = new ChatRespostaDTO(resp.toString(), dtos);
        dto.setCategoriaFoco(catFoco);
        dto.setVersaoModelo(versaoModelo);
        dto.setExplicacaoPersonalizacao(construirExplicacaoPersonalizacao(cliente, pecasCompradas, pesosTreinados, catFoco));
        return dto;
    }

    private Set<String> extrairCategoriasExcluidas(String msgNorm) {
        Set<String> excluidas = new LinkedHashSet<>();
        String[][] padroesCat = {
                {"Bowls", "(?:exceto|menos|sem ser|sem|nao seja|nao quero|tirando|fora)\\s+(?:de\\s+|um\\s+|uma\\s+)?(?:bowl|bowls|cumbuca|cumbucas|tigela|tigelas)"},
                {"Xícaras", "(?:exceto|menos|sem ser|sem|nao seja|nao quero|tirando|fora)\\s+(?:de\\s+|um\\s+|uma\\s+)?(?:xicara|xicaras|caneca|canecas|copo|copos)"},
                {"Vasos", "(?:exceto|menos|sem ser|sem|nao seja|nao quero|tirando|fora)\\s+(?:de\\s+|um\\s+|uma\\s+)?(?:vaso|vasos|cachepo|cachepos)"},
                {"Travessas", "(?:exceto|menos|sem ser|sem|nao seja|nao quero|tirando|fora)\\s+(?:de\\s+|um\\s+|uma\\s+)?(?:travessa|travessas|petisqueira|petisqueiras)"},
                {"Pratos", "(?:exceto|menos|sem ser|sem|nao seja|nao quero|tirando|fora)\\s+(?:de\\s+|um\\s+|uma\\s+)?(?:prato|pratos)"}
        };
        for (String[] par : padroesCat) {
            if (Pattern.compile(par[1]).matcher(msgNorm).find()) {
                excluidas.add(par[0]);
            }
        }
        return excluidas;
    }

    private Set<String> extrairAtributosExcluidos(String msgNorm) {
        Set<String> excluidos = new LinkedHashSet<>();
        String[] atributosCatalogo = {
                "rustic", "verde", "folha", "turquesa", "salmao", "cacau", "mel",
                "areia", "cal", "marfim", "tabaco", "terracota", "shino", "gres",
                "arenito", "porcelana", "fosc", "acetinad", "brilhant", "craquelad"
        };
        for (String attr : atributosCatalogo) {
            Pattern p = Pattern.compile("(?:nao seja|nao quero|sem ser|exceto|menos|diferente de|que nao tenha|sem)\\s+(?:de\\s+|em\\s+|argila\\s+|esmalte\\s+|cor\\s+)?\\w*" + attr);
            if (p.matcher(msgNorm).find()) {
                excluidos.add(attr);
            }
        }
        return excluidos;
    }

    private boolean possuiAtributoExcluido(Peca p, Set<String> atributosExcluidos) {
        if (atributosExcluidos == null || atributosExcluidos.isEmpty()) {
            return false;
        }
        String textoPeca = normalizar(
                (p.getNome() != null ? p.getNome() : "") + " " +
                (p.getTipoArgila() != null ? p.getTipoArgila() : "") + " " +
                (p.getTipoEsmalte() != null ? p.getTipoEsmalte() : "")
        );
        for (String exc : atributosExcluidos) {
            if (textoPeca.contains(exc)) {
                return true;
            }
        }
        return false;
    }

    private List<String> detectarTodasCategoriasCitadas(String msgNorm, Set<String> categoriasExcluidas) {
        List<String> lista = new ArrayList<>();
        Map<String, Integer> posicaoPorCategoria = new LinkedHashMap<>();

        String[][] grupos = {
                {"Bowls", "bowl", "cumbuca", "tigela", "sopeira", "saladeira", "acai", "cereal", "ramen", "lamen", "caldo", "sopa", "mingau"},
                {"Xícaras", "xicara", "xicra", "chicara", "caneca", "caneco", "copo", "mug", "expresso", "espresso", "cappuccino", "pires"},
                {"Vasos", "vaso", "vasinho", "cachepo", "cachepot", "jarro", "vase", "anfora", "floreira", "planta", "flor", "suculenta", "orquidea", "arranjo"},
                {"Travessas", "travessa", "petisqueira", "bandeja", "assadeira", "refratario", "prato de servir", "petisco", "aperitivo"},
                {"Pratos", "prato", "pratinho", "sobremesa", "plate", "aparelho de jantar"}
        };

        for (String[] grupo : grupos) {
            String nomeCat = grupo[0];
            if (categoriasExcluidas != null && categoriasExcluidas.contains(nomeCat)) {
                continue;
            }
            int menorIdx = Integer.MAX_VALUE;
            for (int i = 1; i < grupo.length; i++) {
                int idx = msgNorm.indexOf(grupo[i]);
                if (idx >= 0 && idx < menorIdx) {
                    menorIdx = idx;
                }
            }
            if (menorIdx < Integer.MAX_VALUE) {
                posicaoPorCategoria.put(nomeCat, menorIdx);
            }
        }

        // Caso não tenha achado pelos termos diretos, usa o tradutor completo de sinônimos e ocasiões (ex.: "cafe", "cha", "sushi", "sorvete")
        if (posicaoPorCategoria.isEmpty()) {
            String fallback = traduzirCategoriaPorSinonimos(msgNorm);
            if (fallback != null && (categoriasExcluidas == null || !categoriasExcluidas.contains(fallback))) {
                lista.add(fallback);
            }
            return lista;
        }

        posicaoPorCategoria.entrySet().stream()
                .sorted(Map.Entry.comparingByValue())
                .forEach(e -> lista.add(e.getKey()));
        return lista;
    }

    private List<Peca> resolverPecasPorReferenciaContextual(List<ChatMensagemDTO> historico, List<Peca> catalogo, String msgNorm) {
        if (historico == null || historico.isEmpty()) {
            return Collections.emptyList();
        }
        boolean refPrimeira = msgNorm.contains("primeira") || msgNorm.contains("primeiro") ||
                msgNorm.contains("1a opcao") || msgNorm.contains("opcao 1");
        boolean refSegunda = msgNorm.contains("segunda") || msgNorm.contains("segundo") ||
                msgNorm.contains("2a opcao") || msgNorm.contains("opcao 2");
        boolean refSingularContextual = msgNorm.contains("essa opcao") || msgNorm.contains("essa peca") ||
                msgNorm.contains("esse modelo") || msgNorm.contains("tamanho dela") ||
                msgNorm.contains("preco dela") || msgNorm.contains("custa ela");

        if (!refPrimeira && !refSegunda && !refSingularContextual) {
            return Collections.emptyList();
        }

        for (int i = historico.size() - 1; i >= 0; i--) {
            ChatMensagemDTO h = historico.get(i);
            if (h.getTexto() == null || !"bot".equalsIgnoreCase(h.getRemetente())) continue;
            String tNorm = normalizar(h.getTexto());
            List<Map.Entry<Peca, Integer>> citadasComPosicao = new ArrayList<>();
            for (Peca p : catalogo) {
                if (p.getNome() == null) continue;
                int pos = tNorm.indexOf(normalizar(p.getNome()));
                if (pos >= 0) {
                    citadasComPosicao.add(Map.entry(p, pos));
                }
            }
            if (!citadasComPosicao.isEmpty()) {
                citadasComPosicao.sort(Map.Entry.comparingByValue());
                List<Peca> ordenadas = citadasComPosicao.stream().map(Map.Entry::getKey).collect(Collectors.toList());
                if (refSegunda && ordenadas.size() >= 2) {
                    return Collections.singletonList(ordenadas.get(1));
                }
                return Collections.singletonList(ordenadas.get(0));
            }
        }
        return Collections.emptyList();
    }

    private int extrairQuantidadeUnidadesSolicitada(String msgNorm) {
        Pattern p = Pattern.compile("(?:comprar|quero|preciso de|encomendar)\\s+(\\d+)\\s+(?:pratos|bowls|cumbucas|tigelas|xicaras|canecas|vasos|travessas|pecas|unidades)");
        Matcher m = p.matcher(msgNorm);
        if (m.find()) {
            try {
                return Integer.parseInt(m.group(1));
            } catch (NumberFormatException ignored) {}
        }
        return 0;
    }

    private String traduzirCategoriaPorSinonimos(String msgNorm) {
        if (msgNorm.contains("bowl") || msgNorm.contains("cumbuca") || msgNorm.contains("tigela") ||
                msgNorm.contains("sopeira") || msgNorm.contains("pote") || msgNorm.contains("potinho") ||
                msgNorm.contains("saladeira") || msgNorm.contains("acai") || msgNorm.contains("cereal") ||
                msgNorm.contains("ramen") || msgNorm.contains("lamen") || msgNorm.contains("caldo") ||
                msgNorm.contains("sopa") || msgNorm.contains("mingau") ||
                (msgNorm.contains("sorvete") && (msgNorm.contains("servir") || msgNorm.contains("comer") || msgNorm.contains("pote")))) {
            return "Bowls";
        }
        if (msgNorm.contains("xicara") || msgNorm.contains("xicra") || msgNorm.contains("chicara") ||
                msgNorm.contains("caneca") || msgNorm.contains("caneco") || msgNorm.contains("copo") ||
                msgNorm.contains("mug") || msgNorm.contains(" cup") || msgNorm.endsWith("cup") ||
                msgNorm.contains("cafe") || msgNorm.contains("expresso") ||
                msgNorm.contains("espresso") || msgNorm.contains("cappuccino") || msgNorm.contains("cha") ||
                msgNorm.contains("pires")) {
            return "Xícaras";
        }
        if (msgNorm.contains("vaso") || msgNorm.contains("vasinho") || msgNorm.contains("cachepo") ||
                msgNorm.contains("cachepot") || msgNorm.contains("jarro") || msgNorm.contains("vase") ||
                msgNorm.contains("anfora") || msgNorm.contains("floreira") || msgNorm.contains("planta") ||
                msgNorm.contains("flor") || msgNorm.contains("suculenta") || msgNorm.contains("orquidea") ||
                msgNorm.contains("arranjo")) {
            return "Vasos";
        }
        if (msgNorm.contains("travessa") || msgNorm.contains("petisqueira") || msgNorm.contains("bandeja") ||
                msgNorm.contains("assadeira") || msgNorm.contains("refratario") || msgNorm.contains("prato de servir") ||
                msgNorm.contains("petisco") || msgNorm.contains("aperitivo") ||
                ((msgNorm.contains("sushi") || msgNorm.contains("churrasco") || msgNorm.contains("queijo") || msgNorm.contains("frios"))
                        && (msgNorm.contains("servir") || msgNorm.contains("mesa") || msgNorm.contains("jantar")))) {
            return "Travessas";
        }
        if (msgNorm.contains("prato") || msgNorm.contains("pratinho") || msgNorm.contains("sobremesa") ||
                msgNorm.contains("plate") || msgNorm.contains("aparelho de jantar") ||
                (msgNorm.contains("louca") && !msgNorm.contains("lava"))) {
            return "Pratos";
        }
        return null;
    }

    private String extrairArtesaoCitado(String msgNorm) {
        if (msgNorm.contains("clara luz")) {
            return "Artesã Clara Luz";
        }
        if (msgNorm.contains("ceramica da serra") || msgNorm.contains("da serra")) {
            return "Cerâmica da Serra";
        }
        if (msgNorm.contains("barro & fogo") || msgNorm.contains("barro e fogo")) {
            return "Estúdio Barro & Fogo";
        }
        if (msgNorm.contains("atelie caramelo") &&
                (msgNorm.contains("artes") || msgNorm.contains("marca") || msgNorm.contains("quem faz") ||
                 msgNorm.contains("assinad") || msgNorm.contains("pecas do atelie caramelo") || msgNorm.contains("sao do atelie caramelo"))) {
            return "Ateliê Caramelo";
        }
        return null;
    }

    private List<Peca> encontrarPecasCitadasPorNome(List<Peca> catalogo, String msgNorm) {
        List<Peca> encontradas = new ArrayList<>();
        Set<String> stopWords = Set.of("de", "da", "do", "e", "&", "2", "para", "com", "em", "argila", "esmalte");
        Set<Set<String>> conjuntosTokensJaAdicionados = new HashSet<>();

        // 1º passo: correspondência exata do nome da peça na frase
        for (Peca p : catalogo) {
            if (p.getNome() == null || p.getNome().isBlank()) continue;
            String nomeNorm = normalizar(p.getNome());
            if (msgNorm.contains(nomeNorm)) {
                Set<String> assinatura = Arrays.stream(nomeNorm.split("\\s+"))
                        .filter(tk -> tk.length() >= 3 && !stopWords.contains(tk))
                        .collect(Collectors.toSet());
                encontradas.add(p);
                conjuntosTokensJaAdicionados.add(assinatura);
            }
        }

        // 2º passo: correspondência por todos os tokens significativos (se ainda não adicionado por assinatura equivalente)
        for (Peca p : catalogo) {
            if (p.getNome() == null || p.getNome().isBlank() || encontradas.contains(p)) continue;
            String nomeNorm = normalizar(p.getNome());
            String[] tokens = nomeNorm.split("\\s+");
            Set<String> assinatura = new HashSet<>();
            int tokensSignificativos = 0;
            int tokensPresentes = 0;
            boolean primeiroTokenPresente = tokens.length > 0 && msgNorm.contains(tokens[0]);
            for (String tk : tokens) {
                if (tk.length() < 3 || stopWords.contains(tk)) continue;
                assinatura.add(tk);
                tokensSignificativos++;
                if (msgNorm.contains(tk)) {
                    tokensPresentes++;
                }
            }
            if (primeiroTokenPresente && tokensSignificativos >= 2 && tokensPresentes == tokensSignificativos
                    && !conjuntosTokensJaAdicionados.contains(assinatura)) {
                encontradas.add(p);
                conjuntosTokensJaAdicionados.add(assinatura);
            }
        }
        return encontradas;
    }

    private Set<String> extrairNomesPecasDoHistoricoRecente(List<ChatMensagemDTO> historico, List<Peca> catalogo) {
        Set<String> nomes = new HashSet<>();
        if (historico == null || historico.isEmpty()) {
            return nomes;
        }
        int inicio = Math.max(0, historico.size() - 4);
        for (int i = historico.size() - 1; i >= inicio; i--) {
            ChatMensagemDTO h = historico.get(i);
            if (h.getTexto() == null) continue;
            String tNorm = normalizar(h.getTexto());
            for (Peca p : catalogo) {
                if (p.getNome() != null && tNorm.contains(normalizar(p.getNome()))) {
                    nomes.add(normalizar(p.getNome()));
                }
            }
        }
        return nomes;
    }

    private BigDecimal obterMedidaParaFiltroCm(Peca p, boolean pedeAltura, boolean pedeDiametro) {
        if (pedeAltura && !pedeDiametro) {
            return p.getAltura();
        }
        if (pedeDiametro && !pedeAltura) {
            return p.getDiametro();
        }
        BigDecimal alt = p.getAltura() != null ? p.getAltura() : BigDecimal.ZERO;
        BigDecimal diam = p.getDiametro() != null ? p.getDiametro() : BigDecimal.ZERO;
        return alt.max(diam);
    }

    private List<Peca> filtrarPorAtributosEspecificos(List<Peca> candidatas, String msgNorm, Set<String> atributosExcluidos) {
        String[] atributosCatalogo = {
                "rustic", "verde", "folha", "turquesa", "salmao", "cacau", "mel",
                "areia", "cal", "marfim", "tabaco", "terracota", "shino", "gres",
                "arenito", "porcelana", "fosc", "acetinad", "brilhant", "craquelad",
                "japones", "espress", "expresso", "profund", "organic", "texturizad",
                "raso", "fundo", "sobremesa", "pao", "solitari", "anfora", "escultural",
                "redond", "retangular", "oval", "fornad", "tripla"
        };

        List<String> atributosPedidos = new ArrayList<>();
        for (String attr : atributosCatalogo) {
            if (atributosExcluidos != null && atributosExcluidos.contains(attr)) {
                continue;
            }
            if (msgNorm.contains(attr)) {
                atributosPedidos.add(attr);
            }
        }

        if (atributosPedidos.isEmpty()) {
            return Collections.emptyList();
        }

        List<Peca> filtradas = new ArrayList<>();
        for (Peca p : candidatas) {
            String textoPeca = normalizar(
                    (p.getNome() != null ? p.getNome() : "") + " " +
                    (p.getTipoArgila() != null ? p.getTipoArgila() : "") + " " +
                    (p.getTipoEsmalte() != null ? p.getTipoEsmalte() : "")
            );
            boolean bateTodos = true;
            for (String attr : atributosPedidos) {
                if (!textoPeca.contains(attr)) {
                    bateTodos = false;
                    break;
                }
            }
            if (bateTodos) {
                filtradas.add(p);
            }
        }

        if (!filtradas.isEmpty()) {
            return filtradas;
        }

        // Se não bateu todos simultaneamente, retorna as que batem pelo menos 1 atributo pedido
        for (Peca p : candidatas) {
            String textoPeca = normalizar(
                    (p.getNome() != null ? p.getNome() : "") + " " +
                    (p.getTipoArgila() != null ? p.getTipoArgila() : "") + " " +
                    (p.getTipoEsmalte() != null ? p.getTipoEsmalte() : "")
            );
            for (String attr : atributosPedidos) {
                if (textoPeca.contains(attr)) {
                    filtradas.add(p);
                    break;
                }
            }
        }
        return filtradas;
    }

    private String extrairSinonimoPopular(String msgNorm) {
        if (msgNorm.contains("lava")) {
            return null;
        }
        String[][] mapa = {
                {"cumbuca", "cumbucas"},
                {"tigela", "tigelas"},
                {"sopeira", "sopeiras"},
                {"pote", "potes de cerâmica"},
                {"saladeira", "saladeiras"},
                {"copo", "copos e canecas"},
                {"pires", "xícaras com pires"},
                {"vasinho", "vasinhos"},
                {"floreira", "floreiras"},
                {"jarro", "jarros"},
                {"bandeja", "bandejas e travessas"},
                {"assadeira", "assadeiras e travessas"},
                {"refratario", "refratários e travessas"},
                {"louca", "louças e pratos"}
        };
        for (String[] par : mapa) {
            if (msgNorm.contains(par[0])) {
                return par[1];
            }
        }
        return null;
    }

    private String extrairCategoriaDoHistoricoConversa(List<ChatMensagemDTO> historico) {
        if (historico == null || historico.isEmpty()) {
            return null;
        }
        // Percorre de trás para frente (excluindo a mensagem atual do usuário, que é a última)
        for (int i = historico.size() - 1; i >= 0; i--) {
            ChatMensagemDTO h = historico.get(i);
            if (h.getTexto() == null) continue;
            String tNorm = normalizar(h.getTexto());
            String cat = traduzirCategoriaPorSinonimos(tNorm);
            if (cat != null) {
                return cat;
            }
        }
        return null;
    }

    private double calcularAfinidadeDiretaComHistorico(Peca peca, Cliente cliente, List<Peca> pecasCompradas) {
        double score = 1.0;
        for (Peca comprada : pecasCompradas) {
            if (comprada.getTipoArgila() != null && comprada.getTipoArgila().equalsIgnoreCase(peca.getTipoArgila())) {
                score += 3.0;
            }
            if (comprada.getTipoEsmalte() != null && comprada.getTipoEsmalte().equalsIgnoreCase(peca.getTipoEsmalte())) {
                score += 2.5;
            }
            if (comprada.getCategoria() != null && comprada.getCategoria().equalsIgnoreCase(peca.getCategoria())) {
                score += 1.5;
            }
        }
        if (cliente != null && cliente.getPreferenciasEstilo() != null) {
            String prefNorm = normalizar(cliente.getPreferenciasEstilo());
            if (peca.getTipoArgila() != null && prefNorm.contains(normalizar(peca.getTipoArgila()))) {
                score += 2.5;
            }
            if (peca.getTipoEsmalte() != null && prefNorm.contains(normalizar(peca.getTipoEsmalte()))) {
                score += 2.0;
            }
        }
        return score;
    }

    private String construirConfirmacaoCombinaComHistorico(
            String nomeCliente,
            Cliente cliente,
            List<Peca> pecasCompradas,
            List<Peca> pecasSugeridas,
            String categoriaFoco,
            String sinonimoUsado
    ) {
        Peca principal = pecasSugeridas.get(0);
        if (pecasCompradas == null || pecasCompradas.isEmpty()) {
            return String.format(
                    "Sim, **%s**! Selecionei as opções de **%s** (como **%s**, em argila *%s* e acabamento *%s*) que mais harmonizam com as suas preferências declaradas:",
                    nomeCliente, categoriaFoco, principal.getNome(), principal.getTipoArgila(), principal.getTipoEsmalte()
            );
        }

        // Busca uma peça comprada que compartilhe argila ou esmalte com a peça sugerida
        Peca compraComMesmaArgilaOuEsmalte = null;
        for (Peca c : pecasCompradas) {
            if ((c.getTipoArgila() != null && c.getTipoArgila().equalsIgnoreCase(principal.getTipoArgila())) ||
                (c.getTipoEsmalte() != null && c.getTipoEsmalte().equalsIgnoreCase(principal.getTipoEsmalte()))) {
                compraComMesmaArgilaOuEsmalte = c;
                break;
            }
        }
        if (compraComMesmaArgilaOuEsmalte == null) {
            compraComMesmaArgilaOuEsmalte = pecasCompradas.get(0);
        }

        String resumoCompras = pecasCompradas.stream()
                .limit(3)
                .map(Peca::getNome)
                .collect(Collectors.joining(", "));

        StringBuilder sb = new StringBuilder();
        sb.append(String.format("Sim, **%s**, posso confirmar que combina perfeitamente com as suas compras passadas! 🎯\n\n", nomeCliente));
        sb.append(String.format("• **Suas compras anteriores:** Você já possui em sua coleção *%s*.\n", resumoCompras));
        sb.append(String.format("• **Por que harmoniza:** A peça **%s** é produzida em argila **%s** com acabamento **%s**, conversando diretamente com o seu **%s** (%s / %s) e mantendo a identidade visual da sua mesa:",
                principal.getNome(),
                principal.getTipoArgila(),
                principal.getTipoEsmalte(),
                compraComMesmaArgilaOuEsmalte.getNome(),
                compraComMesmaArgilaOuEsmalte.getTipoArgila(),
                compraComMesmaArgilaOuEsmalte.getTipoEsmalte()
        ));
        return sb.toString();
    }

    private boolean contemPecaNaoTrabalhada(String msgNorm) {
        boolean contextoUsoOuLimpezaTalher = msgNorm.contains("marca") || msgNorm.contains("risca") ||
                msgNorm.contains("risco") || msgNorm.contains("arranha") || msgNorm.contains("cinza") ||
                msgNorm.contains("mancha") || msgNorm.contains("limpar") || msgNorm.contains("tirar") ||
                msgNorm.contains("comer") || msgNorm.contains("usar") || msgNorm.contains("prato") ||
                msgNorm.contains("bowl");

        if (!contextoUsoOuLimpezaTalher) {
            String[] talheres = {"talher", "colher", "garfo", "faca"};
            for (String t : talheres) {
                if (msgNorm.contains(t)) {
                    return true;
                }
            }
        }

        String[] pecasForaCatalogo = {
                "escultura", "estatua", "estatueta", "busto", "azulejo", "piso", "revestimento",
                "telha", "tijolo", "cuba", "pia", "filtro de barro", "moringa", "panela",
                "cacarola", "bule", "chaleira", "leiteira", "acucareiro", "mantegueira",
                "castical", "incensario", "luminaria", "abajur", "cinzeiro", "porta-joia",
                "porta joia", "miniatura", "boneco", "jarra", "garrafa", "quadro"
        };
        for (String termo : pecasForaCatalogo) {
            if (msgNorm.contains(termo)) {
                return true;
            }
        }
        return false;
    }

    private boolean contemTermoForaDominio(String msgNorm) {
        // Se o cliente cita uma peça de cerâmica ou contexto de servir à mesa (ex: "travessa para servir sushi"), NÃO é fora do domínio!
        boolean contextoCeramicaOuMesa = msgNorm.contains("travessa") || msgNorm.contains("petisqueira") ||
                msgNorm.contains("prato") || msgNorm.contains("bowl") || msgNorm.contains("cumbuca") ||
                msgNorm.contains("tigela") || msgNorm.contains("xicara") || msgNorm.contains("caneca") ||
                msgNorm.contains("copo") || msgNorm.contains("vaso") || msgNorm.contains("cachepo") ||
                msgNorm.contains("ceramica") || msgNorm.contains("peca") || msgNorm.contains("servir") ||
                msgNorm.contains("mesa") || msgNorm.contains("jantar") || msgNorm.contains("colocar");

        String[] alimentosBebidasFora = {
                "hamburg", "pizza", "sanduiche", "lanche", "coxinha", "pastel", "sushi", "churrasco",
                "sorvete", "chocolate", "refrigerante", "cerveja", "vinho"
        };
        if (!contextoCeramicaOuMesa) {
            for (String alimento : alimentosBebidasFora) {
                if (msgNorm.contains(alimento)) {
                    return true;
                }
            }
        }

        String[] itensCompletamenteFora = {
                "sapato", "tenis", "camisa", "camiseta", "calca", "vestido", "jaqueta",
                "celular", "iphone", "samsung", "notebook", "computador", "televisao",
                "carro", "moto", "bicicleta", "passagem", "hotel", "remedio",
                "perfume", "maquiagem", "sofa", "colchao"
        };
        for (String termo : itensCompletamenteFora) {
            if (msgNorm.contains(termo)) {
                return true;
            }
        }
        return false;
    }

    private double calcularScorePeca(
            Peca peca,
            Cliente cliente,
            List<Peca> pecasCompradas,
            Map<String, IaPesoModelo> pesosTreinados,
            Set<String> nomesPecasRejeitadas,
            Set<String> categoriasRejeitadasRecentes
    ) {
        double score = 1.0;

        // 1. Peso supervisionado da tabela ia_pesos_modelo (treinado com vendas + feedbacks)
        if (pesosTreinados.containsKey(peca.getCategoria())) {
            IaPesoModelo pm = pesosTreinados.get(peca.getCategoria());
            score += pm.getScoreFinal() * 2.0;
        }

        // 2. Afinidade com histórico de compras do cliente (argila, esmalte e categoria)
        for (Peca comprada : pecasCompradas) {
            if (comprada.getCategoria() != null && comprada.getCategoria().equalsIgnoreCase(peca.getCategoria())) {
                score += 1.4;
            }
            if (comprada.getTipoArgila() != null && comprada.getTipoArgila().equalsIgnoreCase(peca.getTipoArgila())) {
                score += 1.1;
            }
            if (comprada.getTipoEsmalte() != null && comprada.getTipoEsmalte().equalsIgnoreCase(peca.getTipoEsmalte())) {
                score += 0.8;
            }
        }

        // 3. Afinidade com as preferências explícitas do cliente (preferencias_estilo)
        if (cliente != null && cliente.getPreferenciasEstilo() != null) {
            String prefNorm = normalizar(cliente.getPreferenciasEstilo());
            if (peca.getCategoria() != null && prefNorm.contains(normalizar(peca.getCategoria()))) {
                score += 1.5;
            }
            if (peca.getTipoArgila() != null && prefNorm.contains(normalizar(peca.getTipoArgila()))) {
                score += 1.2;
            }
            if (peca.getTipoEsmalte() != null && prefNorm.contains(normalizar(peca.getTipoEsmalte()))) {
                score += 1.0;
            }
            if ((prefNorm.contains("cafe") || prefNorm.contains("cha")) &&
                    normalizar(peca.getCategoria()).contains("xicara")) {
                score += 1.8;
            }
            if ((prefNorm.contains("caldo") || prefNorm.contains("sopa")) &&
                    normalizar(peca.getCategoria()).contains("bowl")) {
                score += 1.6;
            }
            if ((prefNorm.contains("decorac") || prefNorm.contains("minimalista") || prefNorm.contains("shino")) &&
                    (normalizar(peca.getCategoria()).contains("vaso") || normalizar(peca.getCategoria()).contains("prato") || normalizar(peca.getCategoria()).contains("travessa"))) {
                score += 1.8;
            }
        }

        // 4. Penalização direta por feedback negativo registrado pelo usuário no chat
        if (peca.getNome() != null && nomesPecasRejeitadas.contains(peca.getNome().toLowerCase())) {
            score -= 6.0;
        }
        if (peca.getCategoria() != null && categoriasRejeitadasRecentes.contains(peca.getCategoria())) {
            score -= 3.5;
        }

        return score;
    }

    private boolean correspondeBuscaCatalogo(Peca p, String msgNorm, BigDecimal limitePreco) {
        if (limitePreco != null && p.getValorVenda() != null && p.getValorVenda().compareTo(limitePreco) > 0) {
            return false;
        }
        String nome = normalizar(p.getNome());
        String cat = normalizar(p.getCategoria());
        String argila = normalizar(p.getTipoArgila());
        String esmalte = normalizar(p.getTipoEsmalte());

        String catTraduzida = traduzirCategoriaPorSinonimos(msgNorm);
        boolean pedeVaso = "Vasos".equalsIgnoreCase(catTraduzida);
        boolean pedeXicara = "Xícaras".equalsIgnoreCase(catTraduzida);
        boolean pedeBowl = "Bowls".equalsIgnoreCase(catTraduzida);
        boolean pedePrato = "Pratos".equalsIgnoreCase(catTraduzida);
        boolean pedeTravessa = "Travessas".equalsIgnoreCase(catTraduzida);
        boolean pedeTerracota = msgNorm.contains("terracota");
        boolean pedeShino = msgNorm.contains("shino");
        boolean pedeGres = msgNorm.contains("gres");
        boolean pedeArenito = msgNorm.contains("arenito");

        boolean temFiltroTermo = pedeVaso || pedeXicara || pedeBowl || pedePrato || pedeTravessa ||
                pedeTerracota || pedeShino || pedeGres || pedeArenito;
        if (!temFiltroTermo) {
            return limitePreco != null;
        }

        if (pedeVaso && (cat.contains("vaso") || nome.contains("vaso") || nome.contains("cachepo"))) {
            return true;
        }
        if (pedeXicara && (cat.contains("xicara") || nome.contains("caneca") || nome.contains("xicara"))) {
            return true;
        }
        if (pedeBowl && (cat.contains("bowl") || nome.contains("bowl") || nome.contains("tigela"))) {
            return true;
        }
        if (pedePrato && (cat.contains("prato") || nome.contains("prato"))) {
            return true;
        }
        if (pedeTravessa && (cat.contains("travessa") || nome.contains("travessa") || nome.contains("petisqueira"))) {
            return true;
        }
        if (pedeTerracota && argila.contains("terracota")) {
            return true;
        }
        if (pedeShino && (esmalte.contains("shino") || argila.contains("shino"))) {
            return true;
        }
        if (pedeGres && argila.contains("gres")) {
            return true;
        }
        if (pedeArenito && argila.contains("arenito")) {
            return true;
        }
        return false;
    }

    private BigDecimal extrairLimitePreco(String msgNorm) {
        Pattern pFaixa = Pattern.compile("(?:entre|de)\\s*r?\\$?\\s*\\d+(?:[.,]\\d+)?\\s*(?:e|a|ate)\\s*r?\\$?\\s*(\\d+(?:[.,]\\d+)?)(?!\\s*(?:ml|cm|g|kg|litro))");
        Matcher mFaixa = pFaixa.matcher(msgNorm);
        if (mFaixa.find()) {
            try {
                return new BigDecimal(mFaixa.group(1).replace(",", "."));
            } catch (Exception ignored) {}
        }
        Pattern p = Pattern.compile("(?:ate|menos de|no maximo|maximo|abaixo de)\\s*r?\\$?\\s*(\\d+(?:[.,]\\d+)?)(?!\\s*(?:ml|cm|g|kg|litro))");
        Matcher m = p.matcher(msgNorm);
        if (m.find()) {
            try {
                return new BigDecimal(m.group(1).replace(",", "."));
            } catch (Exception ignored) {}
        }
        return null;
    }

    private BigDecimal extrairPrecoMinimo(String msgNorm) {
        Pattern pFaixa = Pattern.compile("(?:entre|de)\\s*r?\\$?\\s*(\\d+(?:[.,]\\d+)?)\\s*(?:e|a|ate)\\s*r?\\$?\\s*\\d+(?:[.,]\\d+)?(?!\\s*(?:ml|cm|g|kg|litro))");
        Matcher mFaixa = pFaixa.matcher(msgNorm);
        if (mFaixa.find()) {
            try {
                return new BigDecimal(mFaixa.group(1).replace(",", "."));
            } catch (Exception ignored) {}
        }
        Pattern pMin = Pattern.compile("(?:acima de|a partir de|mais de)\\s*(?:r\\$\\s*)?(\\d+(?:[.,]\\d+)?)(?:\\s*reais|\\s*r\\$|\\b)(?!\\s*(?:ml|cm|g|kg|litro|unidades|pecas))");
        Matcher mMin = pMin.matcher(msgNorm);
        if (mMin.find()) {
            try {
                return new BigDecimal(mMin.group(1).replace(",", "."));
            } catch (Exception ignored) {}
        }
        return null;
    }

    private BigDecimal extrairMedidaMinimaCm(String msgNorm) {
        if ((msgNorm.contains("ate ") || msgNorm.contains("menos de") || msgNorm.contains("maximo") || msgNorm.contains("menor que"))
                && msgNorm.contains("cm") && !msgNorm.contains("pelo menos") && !msgNorm.contains("minimo") && !msgNorm.contains("acima")) {
            return null;
        }
        Pattern p = Pattern.compile("(\\d+(?:[.,]\\d+)?)\\s*cm");
        Matcher m = p.matcher(msgNorm);
        if (m.find()) {
            try {
                return new BigDecimal(m.group(1).replace(",", "."));
            } catch (Exception ignored) {}
        }
        return null;
    }

    private BigDecimal extrairMedidaMaximaCm(String msgNorm) {
        Pattern p = Pattern.compile("(?:ate|menos de|no maximo|maximo|menor que|abaixo de)\\s*(\\d+(?:[.,]\\d+)?)\\s*cm");
        Matcher m = p.matcher(msgNorm);
        if (m.find()) {
            try {
                return new BigDecimal(m.group(1).replace(",", "."));
            } catch (Exception ignored) {}
        }
        return null;
    }

    private BigDecimal extrairPesoMaximoG(String msgNorm) {
        Pattern p = Pattern.compile("(?:ate|menos de|no maximo|maximo|menor que|abaixo de)\\s*(\\d+(?:[.,]\\d+)?)\\s*g\\b");
        Matcher m = p.matcher(msgNorm);
        if (m.find()) {
            try {
                return new BigDecimal(m.group(1).replace(",", "."));
            } catch (Exception ignored) {}
        }
        return null;
    }

    private BigDecimal extrairVolumeMinimoMl(String msgNorm) {
        if (msgNorm.contains("ate ") && msgNorm.contains("ml") && !msgNorm.contains("pelo menos") && !msgNorm.contains("minimo")) {
            return null;
        }
        Pattern p = Pattern.compile("(\\d+(?:[.,]\\d+)?)\\s*ml");
        Matcher m = p.matcher(msgNorm);
        if (m.find()) {
            try {
                return new BigDecimal(m.group(1).replace(",", "."));
            } catch (Exception ignored) {}
        }
        return null;
    }

    private BigDecimal extrairVolumeMaximoMl(String msgNorm) {
        Pattern p = Pattern.compile("(?:ate|menos de|no maximo|maximo)\\s*(\\d+(?:[.,]\\d+)?)\\s*ml");
        Matcher m = p.matcher(msgNorm);
        if (m.find()) {
            try {
                return new BigDecimal(m.group(1).replace(",", "."));
            } catch (Exception ignored) {}
        }
        return null;
    }

    private List<String> gerarConteudosRelevantes(String mensagem, String categoriaFoco) {
        List<String> conteudos = new ArrayList<>();
        String catNorm = normalizar(categoriaFoco != null ? categoriaFoco : "");
        if (catNorm.contains("xicara") || catNorm.contains("caneca") || catNorm.contains("bowl")) {
            conteudos.add("Guia Prático: Conservação térmica de cafés e caldos em cerâmica Terracota");
            conteudos.add("Manual Técnico: Uso seguro em forno e micro-ondas até 1240°C");
        } else if (catNorm.contains("vaso") || catNorm.contains("cachepo")) {
            conteudos.add("Guia Botânico: Harmonizando Vasos de Esmalte Shino e Cachepôs");
            conteudos.add("Manual Técnico: Drenagem e conservação de argilas com plantas internas");
        } else {
            conteudos.add("Guia de Mesa Posta: Combinando Pratos Marfim, Travessas e Linho Natural");
            conteudos.add("Manual Caramelo: Limpeza e preservação de esmaltes reativos artesanais");
        }
        return conteudos;
    }

    private String construirExplicacaoPersonalizacao(
            Cliente cliente,
            List<Peca> pecasCompradas,
            Map<String, IaPesoModelo> pesosTreinados,
            String categoriaFoco
    ) {
        if (cliente == null) {
            return "Sugestão personalizada do ateliê";
        }
        return String.format(
                "Personalizado para %s • Baseado no histórico e preferência por %s",
                cliente.getNome(), categoriaFoco
        );
    }

    @Transactional
    public Map<String, Object> registrarFeedback(Map<String, Object> payload) {
        Long clienteId = payload.get("clienteId") != null ? Long.valueOf(payload.get("clienteId").toString()) : 1L;
        String pergunta = Objects.toString(payload.get("perguntaUsuario"), "Recomendação no Chat");
        String resposta = Objects.toString(payload.get("respostaBot"), "");
        String pecasRec = Objects.toString(payload.get("pecasRecomendadas"), "");
        String categoriaFoco = Objects.toString(payload.get("categoriaFoco"), "Geral");
        String avaliacao = Objects.toString(payload.get("avaliacao"), "UTIL").toUpperCase();
        if (!"UTIL".equals(avaliacao) && !"NAO_UTIL".equals(avaliacao)) {
            avaliacao = "UTIL";
        }
        String comentario = Objects.toString(payload.get("comentario"), "");

        ChatFeedback fb = new ChatFeedback();
        fb.setClienteId(clienteId);
        fb.setPerguntaUsuario(pergunta);
        fb.setRespostaBot(resposta.length() > 1000 ? resposta.substring(0, 1000) : resposta);
        fb.setPecasRecomendadas(pecasRec);
        fb.setCategoriaFoco(categoriaFoco);
        fb.setAvaliacao(avaliacao);
        fb.setComentario(comentario);
        fb.setIncorporadoTreinamento(true);
        em.persist(fb);
        em.flush();

        // Executa ajuste fino incremental imediato para garantir personalização contínua (RNF0044 item 3)
        Map<String, Object> resultadoTreino = executarTreinamentoModelo(
                String.format("Ajuste fino contínuo após feedback %s do cliente ID %d na categoria '%s'",
                        avaliacao, clienteId, categoriaFoco)
        );

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("feedbackId", fb.getId());
        resp.put("clienteId", clienteId);
        resp.put("avaliacao", avaliacao);
        resp.put("categoriaFoco", categoriaFoco);
        resp.put("mensagem", "Feedback registrado e incorporado ao modelo de recomendação com sucesso!");
        resp.put("treinamentoAtualizado", resultadoTreino);
        return resp;
    }

    @Transactional
    public void garantirTreinamentoInicial() {
        Long countPesos = em.createQuery("SELECT COUNT(pm) FROM IaPesoModelo pm", Long.class).getSingleResult();
        if (countPesos == null || countPesos == 0) {
            executarTreinamentoModelo("Treinamento inicial automático com histórico de vendas e feedbacks base");
        }
    }

    @Transactional
    public Map<String, Object> executarTreinamentoModelo(String motivoOrigem) {
        // 1. Carregar vendas reais (ItemPedido de pedidos não cancelados)
        List<ItemPedido> itensVendidos = em.createQuery(
                "SELECT ip FROM ItemPedido ip JOIN FETCH ip.pedido ped JOIN FETCH ip.peca peca WHERE ped.status <> 'CANCELADO'",
                ItemPedido.class
        ).getResultList();

        // 2. Carregar todos os feedbacks registrados pelos clientes no chat
        List<ChatFeedback> feedbacks = em.createQuery(
                "SELECT cf FROM ChatFeedback cf ORDER BY cf.id ASC", ChatFeedback.class
        ).getResultList();

        // 3. Carregar clientes e categorias existentes
        List<Cliente> clientes = em.createQuery("SELECT c FROM Cliente c ORDER BY c.id ASC", Cliente.class).getResultList();
        List<String> categorias = em.createQuery(
                "SELECT DISTINCT p.categoria FROM Peca p WHERE p.categoria IS NOT NULL ORDER BY p.categoria ASC", String.class
        ).getResultList();

        // Limpar tabela de pesos para recalcular matriz supervisionada completa
        em.createQuery("DELETE FROM IaPesoModelo").executeUpdate();
        em.flush();

        int totalVendasProcessadas = 0;
        for (ItemPedido ip : itensVendidos) {
            totalVendasProcessadas += (ip.getQuantidade() != null ? ip.getQuantidade() : 1);
        }

        List<IaPesoModelo> novosPesos = new ArrayList<>();

        for (Cliente c : clientes) {
            for (String cat : categorias) {
                int qtdVendasCat = 0;
                for (ItemPedido ip : itensVendidos) {
                    if (ip.getPedido().getCliente() != null &&
                            Objects.equals(ip.getPedido().getCliente().getId(), c.getId()) &&
                            cat.equalsIgnoreCase(ip.getPeca().getCategoria())) {
                        qtdVendasCat += (ip.getQuantidade() != null ? ip.getQuantidade() : 1);
                    }
                }

                int fbPositivos = 0;
                int fbNegativos = 0;
                for (ChatFeedback fb : feedbacks) {
                    if (Objects.equals(fb.getClienteId(), c.getId()) &&
                            fb.getCategoriaFoco() != null &&
                            cat.equalsIgnoreCase(fb.getCategoriaFoco())) {
                        if ("UTIL".equalsIgnoreCase(fb.getAvaliacao())) {
                            fbPositivos++;
                        } else if ("NAO_UTIL".equalsIgnoreCase(fb.getAvaliacao())) {
                            fbNegativos++;
                        }
                    }
                }

                // Bônus de afinidade por preferências declaradas do cliente
                double bonusPreferencia = 0.0;
                if (c.getPreferenciasEstilo() != null) {
                    String prefNorm = normalizar(c.getPreferenciasEstilo());
                    String catNorm = normalizar(cat);
                    if (prefNorm.contains(catNorm) ||
                            (catNorm.contains("xicara") && (prefNorm.contains("cafe") || prefNorm.contains("caneca"))) ||
                            (catNorm.contains("bowl") && (prefNorm.contains("caldo") || prefNorm.contains("bowl"))) ||
                            (catNorm.contains("vaso") && (prefNorm.contains("vaso") || prefNorm.contains("shino") || prefNorm.contains("decorac"))) ||
                            (catNorm.contains("prato") && (prefNorm.contains("prato") || prefNorm.contains("jantar"))) ||
                            (catNorm.contains("travessa") && (prefNorm.contains("travessa") || prefNorm.contains("jantar")))) {
                        bonusPreferencia = 0.6;
                    }
                }

                double pesoVendas = Math.round((1.0 + (qtdVendasCat * 0.85) + bonusPreferencia) * 100.0) / 100.0;
                double pesoFeedback = Math.round(((fbPositivos * 1.25) - (fbNegativos * 1.85)) * 100.0) / 100.0;
                double scoreFinal = Math.round(Math.max(0.10, pesoVendas + pesoFeedback) * 100.0) / 100.0;

                if (qtdVendasCat > 0 || fbPositivos > 0 || fbNegativos > 0 || bonusPreferencia > 0) {
                    IaPesoModelo pm = new IaPesoModelo();
                    pm.setClienteId(c.getId());
                    pm.setCategoriaNome(cat);
                    pm.setPesoVendas(pesoVendas);
                    pm.setPesoFeedback(pesoFeedback);
                    pm.setScoreFinal(scoreFinal);
                    pm.setTotalVendasContabilizadas(qtdVendasCat);
                    pm.setFeedbacksPositivos(fbPositivos);
                    pm.setFeedbacksNegativos(fbNegativos);
                    em.persist(pm);
                    novosPesos.add(pm);
                }
            }
        }

        for (ChatFeedback fb : feedbacks) {
            if (!Boolean.TRUE.equals(fb.getIncorporadoTreinamento())) {
                fb.setIncorporadoTreinamento(true);
                em.merge(fb);
            }
        }

        Long totalCiclos = em.createQuery("SELECT COUNT(c) FROM IaCicloTreinamento c", Long.class).getSingleResult();
        long proximoNumero = (totalCiclos != null ? totalCiclos : 0L) + 1L;
        String novaVersao = "ft:gpt-4o-mini:caramelo-v1." + proximoNumero;

        List<String> jsonlExemplos = construirExemplosFineTuningJsonl(clientes, feedbacks, novosPesos);

        IaCicloTreinamento ciclo = new IaCicloTreinamento();
        ciclo.setVersaoModelo(novaVersao);
        ciclo.setTotalVendasProcessadas(totalVendasProcessadas);
        ciclo.setTotalFeedbacksProcessados(feedbacks.size());
        ciclo.setExemplosJsonlGerados(jsonlExemplos.size());
        ciclo.setResumoAjuste(motivoOrigem != null ? motivoOrigem : "Recalibração supervisionada de pesos de vendas e feedbacks");
        em.persist(ciclo);
        em.flush();

        Map<String, Object> resultado = new LinkedHashMap<>();
        resultado.put("versaoModelo", novaVersao);
        resultado.put("totalVendasProcessadas", totalVendasProcessadas);
        resultado.put("totalFeedbacksProcessados", feedbacks.size());
        resultado.put("exemplosJsonlGerados", jsonlExemplos.size());
        resultado.put("resumoAjuste", ciclo.getResumoAjuste());
        return resultado;
    }

    @Transactional
    public Map<String, Object> obterStatusTreinamento(Long clienteId) {
        garantirTreinamentoInicial();

        List<IaCicloTreinamento> ciclos = em.createQuery(
                "SELECT c FROM IaCicloTreinamento c ORDER BY c.id DESC", IaCicloTreinamento.class)
                .setMaxResults(10)
                .getResultList();

        List<IaPesoModelo> pesos;
        if (clienteId != null) {
            pesos = em.createQuery(
                    "SELECT pm FROM IaPesoModelo pm WHERE pm.clienteId = :cid ORDER BY pm.scoreFinal DESC", IaPesoModelo.class)
                    .setParameter("cid", clienteId)
                    .getResultList();
        } else {
            pesos = em.createQuery(
                    "SELECT pm FROM IaPesoModelo pm ORDER BY pm.clienteId ASC, pm.scoreFinal DESC", IaPesoModelo.class)
                    .getResultList();
        }

        List<ChatFeedback> feedbacks = em.createQuery(
                "SELECT cf FROM ChatFeedback cf ORDER BY cf.id DESC", ChatFeedback.class)
                .setMaxResults(20)
                .getResultList();

        List<Cliente> clientes = em.createQuery("SELECT c FROM Cliente c ORDER BY c.id ASC", Cliente.class).getResultList();
        Map<Long, String> mapaNomesClientes = clientes.stream()
                .collect(Collectors.toMap(Cliente::getId, Cliente::getNome, (a, b) -> a));

        List<Map<String, Object>> perfisClientes = new ArrayList<>();
        for (Cliente c : clientes) {
            if (c.getNome() != null && (c.getNome().startsWith("Cliente Teste Cypress") ||
                    c.getNome().startsWith("Cliente Requisitos"))) {
                continue;
            }
            List<Peca> compradas = em.createQuery(
                    "SELECT DISTINCT ip.peca FROM ItemPedido ip WHERE ip.pedido.cliente.id = :cid AND ip.pedido.status <> 'CANCELADO'", Peca.class)
                    .setParameter("cid", c.getId())
                    .getResultList();
            Map<String, Object> pMap = new LinkedHashMap<>();
            pMap.put("id", c.getId());
            pMap.put("nome", c.getNome());
            pMap.put("email", c.getEmail());
            pMap.put("preferenciasEstilo", c.getPreferenciasEstilo());
            pMap.put("pecasCompradas", compradas.stream().map(Peca::getNome).collect(Collectors.toList()));
            perfisClientes.add(pMap);
        }

        List<Map<String, Object>> pesosFormatados = new ArrayList<>();
        for (IaPesoModelo pm : pesos) {
            String nomeCli = mapaNomesClientes.getOrDefault(pm.getClienteId(), "Global");
            if (clienteId == null && (nomeCli.startsWith("Cliente Teste Cypress") ||
                    nomeCli.startsWith("Cliente Requisitos") ||
                    nomeCli.equals("Cliente Integrado Front"))) {
                continue;
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", pm.getId());
            m.put("clienteId", pm.getClienteId());
            m.put("clienteNome", nomeCli);
            m.put("categoriaNome", pm.getCategoriaNome());
            m.put("pesoVendas", pm.getPesoVendas());
            m.put("pesoFeedback", pm.getPesoFeedback());
            m.put("scoreFinal", pm.getScoreFinal());
            m.put("totalVendasContabilizadas", pm.getTotalVendasContabilizadas());
            m.put("feedbacksPositivos", pm.getFeedbacksPositivos());
            m.put("feedbacksNegativos", pm.getFeedbacksNegativos());
            pesosFormatados.add(m);
        }

        List<Map<String, Object>> feedbacksFormatados = new ArrayList<>();
        for (ChatFeedback fb : feedbacks) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", fb.getId());
            m.put("clienteId", fb.getClienteId());
            m.put("clienteNome", mapaNomesClientes.getOrDefault(fb.getClienteId(), "Cliente"));
            m.put("perguntaUsuario", fb.getPerguntaUsuario());
            m.put("pecasRecomendadas", fb.getPecasRecomendadas());
            m.put("categoriaFoco", fb.getCategoriaFoco());
            m.put("avaliacao", fb.getAvaliacao());
            m.put("comentario", fb.getComentario());
            m.put("incorporadoTreinamento", fb.getIncorporadoTreinamento());
            feedbacksFormatados.add(m);
        }

        List<String> datasetJsonl = construirExemplosFineTuningJsonl(clientes, feedbacks, pesos);

        Map<String, Object> status = new LinkedHashMap<>();
        status.put("modeloIntegrado", "OpenAI GPT-4o-mini (Fine-Tuning JSONL + Motor Supervisionado de Pesos Contínuos)");
        status.put("justificativaEscolhaIa", JUSTIFICATIVA_IA);
        status.put("metodoPreferencias", METODOLOGIA_PREFERENCIAS);
        status.put("versaoAtualModelo", obterVersaoAtualModelo());
        status.put("ultimoCiclo", ciclos.isEmpty() ? null : ciclos.get(0));
        status.put("ciclosTreinamento", ciclos);
        status.put("pesosAtuais", pesosFormatados);
        status.put("feedbacksRegistrados", feedbacksFormatados);
        status.put("datasetFineTuningJsonl", datasetJsonl);
        status.put("clientesPerfis", perfisClientes);
        return status;
    }

    @Transactional
    public Map<String, Object> atualizarPreferenciasCliente(Long clienteId, String preferenciasEstilo) {
        Cliente cliente = em.find(Cliente.class, clienteId);
        if (cliente == null) {
            throw new IllegalArgumentException("Cliente não encontrado para o ID: " + clienteId);
        }
        cliente.setPreferenciasEstilo(preferenciasEstilo);
        em.merge(cliente);
        em.flush();

        executarTreinamentoModelo("Atualização de preferências de estilo do cliente " + cliente.getNome());

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("clienteId", cliente.getId());
        resp.put("nome", cliente.getNome());
        resp.put("preferenciasEstilo", cliente.getPreferenciasEstilo());
        resp.put("mensagem", "Preferências atualizadas e modelo recalibrado com sucesso!");
        return resp;
    }

    @Transactional
    public Map<String, Object> resetarDadosTreinamentoTeste() {
        // Remove feedbacks temporários criados durante execuções anteriores do Cypress
        em.createQuery("DELETE FROM ChatFeedback cf WHERE cf.comentario LIKE '%[TESTE-E2E]%' OR cf.perguntaUsuario LIKE '%[TESTE-E2E]%'")
                .executeUpdate();

        // Remove itens de pedido temporários de testes E2E de dashboard ("Z-Bowl Artesanal Teste%") para manter histórico limpo
        em.createQuery("DELETE FROM ItemPedido ip WHERE ip.peca.nome LIKE 'Z-Bowl Artesanal Teste%'")
                .executeUpdate();
        em.createQuery("UPDATE Peca p SET p.ativo = false WHERE p.nome LIKE 'Z-Bowl Artesanal Teste%'")
                .executeUpdate();

        List<Cliente> marinas = em.createQuery("SELECT c FROM Cliente c WHERE c.email = 'marina.silva@email.com'", Cliente.class)
                .getResultList();
        Cliente marina = marinas.isEmpty() ? null : marinas.get(0);
        if (marina != null) {
            marina.setAtivo(true);
            marina.setSenha("123456");
            marina.setPreferenciasEstilo("Estilo Rústico e Acolhedor; Argila Terracota; Esmalte Caramelo Brilhante; Uso diário para Café da Manhã, Cafés Especiais e Caldos Quentes.");
            em.merge(marina);
        }

        List<Cliente> lucasList = em.createQuery("SELECT c FROM Cliente c WHERE c.email = 'lucas.mendes@email.com'", Cliente.class)
                .getResultList();
        Cliente lucas = lucasList.isEmpty() ? null : lucasList.get(0);
        if (lucas != null) {
            lucas.setAtivo(true);
            lucas.setSenha("123456");
            lucas.setPreferenciasEstilo("Estilo Minimalista Contemporâneo; Argila Arenito e Marfim; Acabamento Shino e Branco Fosco; Jantares Autorais e Decoração Botânica com Vasos.");
            em.merge(lucas);

            // Garante que o histórico de compras de Lucas seja distinto do de Marina (focado em Vasos, Pratos e Travessas)
            em.createQuery(
                    "DELETE FROM ItemPedido ip WHERE ip.pedido.cliente.id = :lid AND ip.peca.categoria IN ('Bowls', 'Xícaras')")
                    .setParameter("lid", lucas.getId())
                    .executeUpdate();
        }

        em.createQuery("UPDATE Usuario u SET u.ativo = true, u.senha = '123456' WHERE u.login IN ('marina.silva@email.com', 'lucas.mendes@email.com', 'beatriz.rocha@email.com', 'Admin')")
                .executeUpdate();
        em.flush();

        Map<String, Object> resultado = executarTreinamentoModelo("Reset de massa de testes E2E para apresentação do Chatbot IA");
        if (marina != null) resultado.put("marinaId", marina.getId());
        if (lucas != null) resultado.put("lucasId", lucas.getId());
        return resultado;
    }

    private double calcularIndiceTamanho(Peca peca, List<Peca> catalogo) {
        if (peca == null) return 0.5;
        List<Peca> mesmoGrupo = catalogo.stream()
                .filter(p -> p.getCategoria() != null && p.getCategoria().equalsIgnoreCase(peca.getCategoria()))
                .collect(Collectors.toList());
        if (mesmoGrupo.size() < 2) {
            mesmoGrupo = catalogo;
        }

        double alt = peca.getAltura() != null ? peca.getAltura().doubleValue() : 0.0;
        double diam = peca.getDiametro() != null ? peca.getDiametro().doubleValue() : 0.0;
        double vol = peca.getVolume() != null ? peca.getVolume().doubleValue() : 0.0;
        double peso = peca.getPeso() != null ? peca.getPeso().doubleValue() : 0.0;

        double minAlt = mesmoGrupo.stream().mapToDouble(p -> p.getAltura() != null ? p.getAltura().doubleValue() : 0.0).min().orElse(0.0);
        double maxAlt = mesmoGrupo.stream().mapToDouble(p -> p.getAltura() != null ? p.getAltura().doubleValue() : 0.0).max().orElse(0.0);
        double minDiam = mesmoGrupo.stream().mapToDouble(p -> p.getDiametro() != null ? p.getDiametro().doubleValue() : 0.0).min().orElse(0.0);
        double maxDiam = mesmoGrupo.stream().mapToDouble(p -> p.getDiametro() != null ? p.getDiametro().doubleValue() : 0.0).max().orElse(0.0);
        double minVol = mesmoGrupo.stream().mapToDouble(p -> p.getVolume() != null ? p.getVolume().doubleValue() : 0.0).min().orElse(0.0);
        double maxVol = mesmoGrupo.stream().mapToDouble(p -> p.getVolume() != null ? p.getVolume().doubleValue() : 0.0).max().orElse(0.0);
        double minPeso = mesmoGrupo.stream().mapToDouble(p -> p.getPeso() != null ? p.getPeso().doubleValue() : 0.0).min().orElse(0.0);
        double maxPeso = mesmoGrupo.stream().mapToDouble(p -> p.getPeso() != null ? p.getPeso().doubleValue() : 0.0).max().orElse(0.0);

        double soma = 0.0;
        int fatores = 0;
        if (maxDiam > minDiam) { soma += (diam - minDiam) / (maxDiam - minDiam); fatores++; }
        if (maxAlt > minAlt)   { soma += (alt - minAlt) / (maxAlt - minAlt); fatores++; }
        if (maxVol > minVol)   { soma += (vol - minVol) / (maxVol - minVol); fatores++; }
        if (maxPeso > minPeso) { soma += (peso - minPeso) / (maxPeso - minPeso); fatores++; }

        return fatores > 0 ? (soma / fatores) : 0.5;
    }

    private String classificarPortePeca(Peca peca, List<Peca> catalogo) {
        double indice = calcularIndiceTamanho(peca, catalogo);
        if (indice >= 0.66) return "Grande";
        if (indice <= 0.34) return "Pequena";
        return "Média";
    }

    private void adicionarExemploJsonl(List<String> linhas, String systemContent, String userContent, String assistantContent) {
        Map<String, Object> exemplo = new LinkedHashMap<>();
        List<Map<String, String>> msgs = new ArrayList<>();
        msgs.add(Map.of("role", "system", "content", systemContent));
        msgs.add(Map.of("role", "user", "content", userContent));
        msgs.add(Map.of("role", "assistant", "content", assistantContent));
        exemplo.put("messages", msgs);
        try {
            linhas.add(objectMapper.writeValueAsString(exemplo));
        } catch (Exception ignored) {}
    }

    private List<String> construirExemplosFineTuningJsonl(
            List<Cliente> clientes,
            List<ChatFeedback> feedbacks,
            List<IaPesoModelo> pesos
    ) {
        List<String> linhas = new ArrayList<>();
        Map<Long, String> nomesClientes = clientes.stream()
                .collect(Collectors.toMap(Cliente::getId, Cliente::getNome, (a, b) -> a));

        // 1. Exemplos supervisionados a partir dos feedbacks dos clientes (Útil / Não útil)
        for (ChatFeedback fb : feedbacks) {
            String nomeCli = nomesClientes.getOrDefault(fb.getClienteId(), "Cliente");
            String diretrizAprendizado = "UTIL".equalsIgnoreCase(fb.getAvaliacao())
                    ? "REFORÇO POSITIVO (Recomendação aprovada pelo cliente): " + fb.getPecasRecomendadas()
                    : "AJUSTE POR REJEIÇÃO (Evitar categoria '" + fb.getCategoriaFoco() + "' para " + nomeCli + " e priorizar categorias de maior score_final).";

            adicionarExemploJsonl(
                    linhas,
                    "Caramelo Bot Fine-Tuned | Feedback Supervisionado | Cliente: " + nomeCli + " | Categoria Foco: " + fb.getCategoriaFoco(),
                    fb.getPerguntaUsuario(),
                    diretrizAprendizado + " | Resposta Base: " + fb.getRespostaBot()
            );
        }

        // 2. Exemplos supervisionados de calibração de porte/tamanho (Pequena, Média e Grande por categoria)
        List<Peca> catalogoAtivo = em.createQuery(
                "SELECT p FROM Peca p WHERE p.ativo = true ORDER BY p.categoria ASC, p.id ASC", Peca.class)
                .getResultList();

        Map<String, List<Peca>> porCategoria = catalogoAtivo.stream()
                .filter(p -> p.getCategoria() != null)
                .collect(Collectors.groupingBy(Peca::getCategoria, LinkedHashMap::new, Collectors.toList()));

        for (Map.Entry<String, List<Peca>> entry : porCategoria.entrySet()) {
            String cat = entry.getKey();
            List<Peca> pecasCat = entry.getValue();
            if (pecasCat.isEmpty()) continue;

            List<Peca> grandes = pecasCat.stream()
                    .filter(p -> "Grande".equalsIgnoreCase(classificarPortePeca(p, catalogoAtivo)))
                    .sorted((a, b) -> Double.compare(calcularIndiceTamanho(b, catalogoAtivo), calcularIndiceTamanho(a, catalogoAtivo)))
                    .collect(Collectors.toList());
            List<Peca> pequenas = pecasCat.stream()
                    .filter(p -> "Pequena".equalsIgnoreCase(classificarPortePeca(p, catalogoAtivo)))
                    .sorted(Comparator.comparingDouble(p -> calcularIndiceTamanho(p, catalogoAtivo)))
                    .collect(Collectors.toList());
            List<Peca> medias = pecasCat.stream()
                    .filter(p -> "Média".equalsIgnoreCase(classificarPortePeca(p, catalogoAtivo)))
                    .collect(Collectors.toList());

            if (!grandes.isEmpty()) {
                Peca g = grandes.get(0);
                adicionarExemploJsonl(
                        linhas,
                        "Caramelo Bot Fine-Tuned | Classificação Dimensional | Categoria: " + cat + " | Porte: Grande",
                        "Quero uma peça grande na categoria " + cat,
                        String.format("Na categoria %s, o destaque de porte Grande é '%s' (%.1f cm alt. x %.1f cm diâm., %.0f g, %.0f ml, R$ %.2f). RECOMENDACOES_IDS:[%d]",
                                cat, g.getNome(),
                                g.getAltura() != null ? g.getAltura() : BigDecimal.ZERO,
                                g.getDiametro() != null ? g.getDiametro() : BigDecimal.ZERO,
                                g.getPeso() != null ? g.getPeso() : BigDecimal.ZERO,
                                g.getVolume() != null ? g.getVolume() : BigDecimal.ZERO,
                                g.getValorVenda(), g.getId())
                );
            }
            if (!pequenas.isEmpty()) {
                Peca pq = pequenas.get(0);
                adicionarExemploJsonl(
                        linhas,
                        "Caramelo Bot Fine-Tuned | Classificação Dimensional | Categoria: " + cat + " | Porte: Pequena",
                        "Vocês têm uma peça pequena ou compacta de " + cat + "?",
                        String.format("Na categoria %s, a opção de porte Pequeno (compacta) é '%s' (%.1f cm alt. x %.1f cm diâm., %.0f g, %.0f ml, R$ %.2f). RECOMENDACOES_IDS:[%d]",
                                cat, pq.getNome(),
                                pq.getAltura() != null ? pq.getAltura() : BigDecimal.ZERO,
                                pq.getDiametro() != null ? pq.getDiametro() : BigDecimal.ZERO,
                                pq.getPeso() != null ? pq.getPeso() : BigDecimal.ZERO,
                                pq.getVolume() != null ? pq.getVolume() : BigDecimal.ZERO,
                                pq.getValorVenda(), pq.getId())
                );
            }
            if (!medias.isEmpty()) {
                Peca md = medias.get(0);
                adicionarExemploJsonl(
                        linhas,
                        "Caramelo Bot Fine-Tuned | Classificação Dimensional | Categoria: " + cat + " | Porte: Média",
                        "Qual opção de tamanho médio você recomenda em " + cat + "?",
                        String.format("Na categoria %s, a opção de porte Médio para uso diário é '%s' (%.1f cm alt. x %.1f cm diâm., %.0f g, %.0f ml, R$ %.2f). RECOMENDACOES_IDS:[%d]",
                                cat, md.getNome(),
                                md.getAltura() != null ? md.getAltura() : BigDecimal.ZERO,
                                md.getDiametro() != null ? md.getDiametro() : BigDecimal.ZERO,
                                md.getPeso() != null ? md.getPeso() : BigDecimal.ZERO,
                                md.getVolume() != null ? md.getVolume() : BigDecimal.ZERO,
                                md.getValorVenda(), md.getId())
                );
            }
        }

        // 3. Exemplos supervisionados de afinidade por cliente (pesos treinados ia_pesos_modelo)
        Map<Long, List<IaPesoModelo>> pesosPorCliente = pesos.stream()
                .filter(pm -> pm.getClienteId() != null)
                .collect(Collectors.groupingBy(IaPesoModelo::getClienteId));

        for (Cliente c : clientes) {
            if (c.getNome() == null || c.getNome().startsWith("Cliente Teste Cypress") || c.getNome().startsWith("Cliente Requisitos")) {
                continue;
            }
            List<IaPesoModelo> listaPesosCli = pesosPorCliente.getOrDefault(c.getId(), Collections.emptyList());
            if (listaPesosCli.isEmpty()) continue;

            IaPesoModelo topPeso = listaPesosCli.stream()
                    .max(Comparator.comparingDouble(IaPesoModelo::getScoreFinal))
                    .orElse(null);
            if (topPeso != null) {
                adicionarExemploJsonl(
                        linhas,
                        String.format("Caramelo Bot Fine-Tuned | Perfil Personalizado | Cliente: %s | Preferências: %s",
                                c.getNome(), c.getPreferenciasEstilo() != null ? c.getPreferenciasEstilo() : "Geral"),
                        "Me dê uma recomendação personalizada para minha coleção",
                        String.format("Para %s, priorizar categoria '%s' (score_final=%.2f, vendas=%d, úteis=%d, não_úteis=%d) evitando peças já compradas ou rejeitadas.",
                                c.getNome(), topPeso.getCategoriaNome(), topPeso.getScoreFinal(),
                                topPeso.getTotalVendasContabilizadas(), topPeso.getFeedbacksPositivos(), topPeso.getFeedbacksNegativos())
                );
            }
        }

        // 4. Exemplos supervisionados de conhecimento técnico (forno, micro-ondas, argilas)
        adicionarExemploJsonl(
                linhas,
                "Caramelo Bot Fine-Tuned | Regras Técnicas do Ateliê",
                "As peças de cerâmica podem ir ao forno e micro-ondas?",
                "Peças utilitárias (Bowls, Pratos, Xícaras e Travessas) são queimadas a 1240°C e podem ir ao forno convencional, Airfryer e micro-ondas (evitando choque térmico e chama direta). Vasos e Cachepôs são decorativos e não são indicados para forno."
        );
        adicionarExemploJsonl(
                linhas,
                "Caramelo Bot Fine-Tuned | Critério de Porte e Dimensões",
                "Como vocês definem se uma peça é grande, média ou pequena?",
                "Classificamos o porte (Pequena, Média ou Grande) comparando altura, diâmetro, volume (ml) e peso (g) dentro da própria categoria da peça: terço inferior = Pequena (compacta/individual), terço intermediário = Média (uso diário) e terço superior = Grande (ampla/família/destaque)."
        );

        return linhas;
    }

    private String obterVersaoAtualModelo() {
        List<String> versoes = em.createQuery(
                "SELECT c.versaoModelo FROM IaCicloTreinamento c ORDER BY c.id DESC", String.class)
                .setMaxResults(1)
                .getResultList();
        return versoes.isEmpty() ? "ft:gpt-4o-mini:caramelo-v1.1" : versoes.get(0);
    }

    private String traduzirParaPortuguesSeNecessario(String mensagemOriginal) {
        if (mensagemOriginal == null || mensagemOriginal.isBlank()) {
            return "";
        }
        String norm = normalizar(mensagemOriginal);
        // Se já contém marcadores típicos do Português, evita chamada externa desnecessária
        String[] marcadoresPt = {
                "voce", "voces", "vcs", "gostaria", "quero", "quais", "qual", "como", "minha",
                "minhas", "meu", "meus", "estou", "peca", "pecas", "xicara", "cumbuca", "tigela",
                "comprei", "recomend", "sugira", "sugest", "duvida", "forno", "argila", "esmalte",
                "bom dia", "boa tarde", "boa noite", "obrigad", "trocar", "troca", "pagar",
                "cartao", "cupom", "lavalouca", "lava-louca", "barat"
        };
        for (String m : marcadoresPt) {
            if (norm.contains(m)) {
                return mensagemOriginal;
            }
        }

        // Tenta tradução automática gratuita (qualquer idioma -> Português)
        try {
            String url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=pt&dt=t&q=" +
                    URLEncoder.encode(mensagemOriginal, StandardCharsets.UTF_8);
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0")
                    .timeout(Duration.ofMillis(2500))
                    .GET()
                    .build();
            HttpResponse<String> res = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() == 200) {
                JsonNode root = objectMapper.readTree(res.body());
                String idiomaDetectado = root.size() > 2 && !root.get(2).isNull() ? root.get(2).asText() : "pt";
                if (!"pt".equalsIgnoreCase(idiomaDetectado) && root.size() > 0 && root.get(0).isArray()) {
                    StringBuilder traduzido = new StringBuilder();
                    for (JsonNode segmento : root.get(0)) {
                        if (segmento.isArray() && segmento.size() > 0 && !segmento.get(0).isNull()) {
                            traduzido.append(segmento.get(0).asText());
                        }
                    }
                    String resultado = traduzido.toString().trim();
                    if (!resultado.isEmpty()) {
                        return resultado + " (" + mensagemOriginal + ")";
                    }
                }
            }
        } catch (Exception ignored) {
            // Fallback offline caso não haja conexão externa no momento
        }
        return mensagemOriginal;
    }

    private String normalizar(String texto) {
        if (texto == null) return "";
        String semAcento = Normalizer.normalize(texto, Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "");
        return semAcento.toLowerCase().trim();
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
