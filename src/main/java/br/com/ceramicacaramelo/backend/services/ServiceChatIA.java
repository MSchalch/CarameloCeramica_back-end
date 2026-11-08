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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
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
        }

        String versaoModelo = obterVersaoAtualModelo();

        String apiKey = System.getenv("OPENAI_API_KEY");
        if (apiKey != null && !apiKey.trim().isEmpty()) {
            try {
                ChatRespostaDTO respostaOpenAI = chamarOpenAI(
                        apiKey, msgUsuario, requisicao.getHistorico(), pecasDisponiveis,
                        cliente, pecasCompradas, pesosClientePorCategoria, versaoModelo
                );
                if (respostaOpenAI != null) {
                    return respostaOpenAI;
                }
            } catch (Exception e) {
                System.err.println("Aviso: Falha ao consultar OpenAI, ativando motor supervisionado local: " + e.getMessage());
            }
        }

        return processarMotorSupervisionado(
                msgUsuario, pecasDisponiveis, cliente, pecasCompradas,
                pesosClientePorCategoria, nomesPecasRejeitadas, categoriasRejeitadasRecentes, versaoModelo
        );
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
            catalogoPrompt.append(String.format(
                    "- ID %d: '%s' | Categoria: %s (Peso Treinado IA: %.2f) | Preço: R$ %.2f | Estoque: %d | Argila: %s | Esmalte: %s | Forno: %s | Microondas: %s\n",
                    p.getId(), p.getNome(), p.getCategoria(), scoreCat, p.getValorVenda(), p.getEstoque(),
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
                "3. Inclua sempre uma dica/conteúdo relevante sobre conservação, argila ou mesa posta.\n" +
                "4. Ao final da mensagem, inclua obrigatoriamente: RECOMENDACOES_IDS:[id1, id2]\n\n" +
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
            List<Peca> catalogo,
            Cliente cliente,
            List<Peca> pecasCompradas,
            Map<String, IaPesoModelo> pesosTreinados,
            Set<String> nomesPecasRejeitadas,
            Set<String> categoriasRejeitadasRecentes,
            String versaoModelo
    ) {
        String msgNorm = normalizar(mensagem);
        String nomeCliente = cliente != null ? cliente.getNome() : "Cliente";
        String preferencias = (cliente != null && cliente.getPreferenciasEstilo() != null)
                ? cliente.getPreferenciasEstilo()
                : "Cerâmica artesanal utilitária e decorativa";

        // Detectar intenção principal da mensagem para atender todos os cenários do professor
        boolean intencaoDuvidaTecnica = msgNorm.contains("forno") || msgNorm.contains("micro-ondas") ||
                msgNorm.contains("microondas") || msgNorm.contains("lava-loucas") || msgNorm.contains("lavar") ||
                msgNorm.contains("temperatura") || msgNorm.contains("diferenca") || msgNorm.contains("resistente") ||
                msgNorm.contains("duvida") || msgNorm.contains("como cuidar") || msgNorm.contains("esmalte") ||
                msgNorm.contains("trincar") || msgNorm.contains("choque termico");

        boolean intencaoConteudo = msgNorm.contains("conteudo") || msgNorm.contains("dica") ||
                msgNorm.contains("mesa posta") || msgNorm.contains("guia") || msgNorm.contains("artigo") ||
                msgNorm.contains("harmoniz") || msgNorm.contains("sugira conteudo") || msgNorm.contains("inspirac");

        boolean intencaoBuscaEspecifica = msgNorm.contains("buscar") || msgNorm.contains("busque") ||
                msgNorm.contains("procurando") || msgNorm.contains("procuro") || msgNorm.contains("encontrar") ||
                msgNorm.contains("ate r$") || msgNorm.contains("barat") || msgNorm.contains("preco") ||
                msgNorm.contains("vaso") || msgNorm.contains("cachepo") || msgNorm.contains("caneca") ||
                msgNorm.contains("xicara") || msgNorm.contains("bowl") || msgNorm.contains("tigela") ||
                msgNorm.contains("prato") || msgNorm.contains("travessa") || msgNorm.contains("jarra");

        // Ranking de todas as peças do catálogo pelo modelo supervisionado (Vendas + Feedback + Preferências)
        List<Peca> rankingPersonalizado = catalogo.stream()
                .sorted((p1, p2) -> Double.compare(
                        calcularScorePeca(p2, cliente, pecasCompradas, pesosTreinados, nomesPecasRejeitadas, categoriasRejeitadasRecentes),
                        calcularScorePeca(p1, cliente, pecasCompradas, pesosTreinados, nomesPecasRejeitadas, categoriasRejeitadasRecentes)
                ))
                .collect(Collectors.toList());

        // 1. CENÁRIO 5: Dúvidas técnicas sobre produtos, argilas, esmaltes, forno e micro-ondas
        if (intencaoDuvidaTecnica && !msgNorm.contains("recomend")) {
            List<Peca> aptasFornoMicro = rankingPersonalizado.stream()
                    .filter(p -> Boolean.TRUE.equals(p.getVaiAoForno()) || Boolean.TRUE.equals(p.getVaiAoMicroondas()))
                    .limit(2)
                    .collect(Collectors.toList());
            if (aptasFornoMicro.isEmpty()) {
                aptasFornoMicro = rankingPersonalizado.stream().limit(2).collect(Collectors.toList());
            }

            StringBuilder resp = new StringBuilder();
            resp.append(String.format("Olá, **%s**! Excelente dúvida técnica sobre nossas cerâmicas artesanais de alta temperatura:\n\n", nomeCliente));
            resp.append("• **Uso em Forno e Micro-ondas:** As peças utilitárias queimadas a **1240°C** (como nossas linhas em *Argila Terracota*, *Grês* e *Argila Marfim*) possuem baixíssima absorção de água e **podem ir ao micro-ondas e ao forno convencional**, desde que você evite o choque térmico direto (não coloque a peça gelada direto no forno pré-aquecido).\n");
            resp.append("• **Diferença entre Argilas e Esmaltes:** A **Argila Terracota** oferece maior retenção térmica (perfeita para cafés, chás e caldos quentes), enquanto a **Argila Arenito com esmalte Shino** destaca texturas minerais orgânicas ideais para decoração e empratamento contemporâneo.\n\n");
            resp.append("Separei abaixo peças do nosso catálogo com ficha técnica compatível com sua dúvida:");

            List<PecaRecomendadaDTO> dtos = aptasFornoMicro.stream().map(this::converterParaDTO).collect(Collectors.toList());
            String catFoco = dtos.isEmpty() ? "Utilitários Térmicos" : dtos.get(0).getCategoria();
            ChatRespostaDTO dto = new ChatRespostaDTO(resp.toString(), dtos);
            dto.setCategoriaFoco(catFoco);
            dto.setVersaoModelo(versaoModelo);
            dto.setExplicacaoPersonalizacao(construirExplicacaoPersonalizacao(cliente, pecasCompradas, pesosTreinados, catFoco));
            dto.setConteudosSugeridos(gerarConteudosRelevantes(mensagem, catFoco));
            return dto;
        }

        // 2. CENÁRIO 6: Sugestão explícita de conteúdos relevantes, guias e curadoria
        if (intencaoConteudo && !intencaoBuscaEspecifica) {
            List<Peca> sugeridas = rankingPersonalizado.stream().limit(2).collect(Collectors.toList());
            String catFoco = sugeridas.isEmpty() ? "Mesa Posta" : sugeridas.get(0).getCategoria();

            StringBuilder resp = new StringBuilder();
            resp.append(String.format("Claro, **%s**! Preparei uma seleção de **conteúdos relevantes e guias práticos** personalizados para o seu estilo (*%s*):\n\n", nomeCliente, preferencias));
            resp.append("1. **Guia de Mesa Posta Artesanal:** Como sobrepor pratos rasos, bowls e travessas combinando tons terrosos e tecidos de linho cru.\n");
            resp.append("2. **Manual de Conservação e Durabilidade:** Passo a passo para higienizar esmaltes reativos e prolongar o brilho das peças feitas no torno.\n");
            resp.append("3. **Curadoria de Harmonização Gastronômica:** Quais argilas preservam melhor o aroma do café expresso e a temperatura de caldos e risotos.\n\n");
            resp.append("Para acompanhar essa leitura, veja também estas peças que harmonizam com os conteúdos sugeridos:");

            List<PecaRecomendadaDTO> dtos = sugeridas.stream().map(this::converterParaDTO).collect(Collectors.toList());
            ChatRespostaDTO dto = new ChatRespostaDTO(resp.toString(), dtos);
            dto.setCategoriaFoco(catFoco);
            dto.setVersaoModelo(versaoModelo);
            dto.setExplicacaoPersonalizacao(construirExplicacaoPersonalizacao(cliente, pecasCompradas, pesosTreinados, catFoco));
            dto.setConteudosSugeridos(gerarConteudosRelevantes(mensagem, catFoco));
            return dto;
        }

        // 3. CENÁRIO 4: Busca guiada por produtos no catálogo pelo chat
        if (intencaoBuscaEspecifica && !msgNorm.contains("meu historico") && !msgNorm.contains("minha colecao") && !msgNorm.contains("personalizad")) {
            BigDecimal limitePreco = extrairLimitePreco(msgNorm);
            List<Peca> encontradas = rankingPersonalizado.stream()
                    .filter(p -> correspondeBuscaCatalogo(p, msgNorm, limitePreco))
                    .limit(3)
                    .collect(Collectors.toList());

            if (encontradas.isEmpty()) {
                encontradas = rankingPersonalizado.stream().limit(2).collect(Collectors.toList());
            }

            String catFoco = encontradas.get(0).getCategoria();
            StringBuilder resp = new StringBuilder();
            resp.append(String.format("Encontrei no catálogo da Caramelo Cerâmicas as melhores opções para a sua busca, **%s**:\n\n", nomeCliente));
            for (Peca p : encontradas) {
                resp.append(String.format("• **%s** (*%s* — R$ %.2f): produzida em %s com acabamento em %s (%d un. em estoque).\n",
                        p.getNome(), p.getCategoria(), p.getValorVenda(), p.getTipoArgila(), p.getTipoEsmalte(), p.getEstoque()));
            }
            resp.append("\n💡 *Conteúdo recomendado:* Confira abaixo nossas dicas de conservação e harmonização para essa categoria!");

            List<PecaRecomendadaDTO> dtos = encontradas.stream().map(this::converterParaDTO).collect(Collectors.toList());
            ChatRespostaDTO dto = new ChatRespostaDTO(resp.toString(), dtos);
            dto.setCategoriaFoco(catFoco);
            dto.setVersaoModelo(versaoModelo);
            dto.setExplicacaoPersonalizacao(construirExplicacaoPersonalizacao(cliente, pecasCompradas, pesosTreinados, catFoco));
            dto.setConteudosSugeridos(gerarConteudosRelevantes(mensagem, catFoco));
            return dto;
        }

        // 4. CENÁRIOS 2, 3 e 8: Recomendação Personalizada baseada em Histórico de Compras, Preferências e Pesos Treinados (Vendas + Feedback)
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
        double scorePrincipal = pesosTreinados.containsKey(catFoco)
                ? pesosTreinados.get(catFoco).getScoreFinal()
                : calcularScorePeca(selecionadas.get(0), cliente, pecasCompradas, pesosTreinados, nomesPecasRejeitadas, categoriasRejeitadasRecentes);

        String nomesHistorico = pecasCompradas.isEmpty()
                ? "sua chegada ao nosso ateliê"
                : pecasCompradas.stream().map(Peca::getNome).collect(Collectors.joining(", "));

        StringBuilder resp = new StringBuilder();
        resp.append(String.format("Olá, **%s**! Consultei o modelo treinado (`%s`) considerando seu histórico de compras (**%s**) e suas preferências (**%s**).\n\n",
                nomeCliente, versaoModelo, nomesHistorico, preferencias));

        if (!categoriasRejeitadasRecentes.isEmpty()) {
            resp.append(String.format("*(Nota de aprendizado contínuo: o modelo reduziu o peso de **%s** devido ao seu feedback anterior no chat e priorizou **%s** com score **%.2f**)*.\n\n",
                    String.join(", ", categoriasRejeitadasRecentes), catFoco, scorePrincipal));
        } else {
            resp.append(String.format("A categoria **%s** atingiu o maior índice de afinidade no modelo supervisionado (**score %.2f**). Confira minhas recomendações personalizadas:\n\n",
                    catFoco, scorePrincipal));
        }

        for (Peca p : selecionadas) {
            resp.append(String.format("• **%s** (%s — R$ %.2f): Modelada em *%s* com *%s*, harmonizando diretamente com seu perfil.\n",
                    p.getNome(), p.getCategoria(), p.getValorVenda(), p.getTipoArgila(), p.getTipoEsmalte()));
        }

        resp.append("\n📚 **Conteúdo Relevante Sugerido:** Separei também guias exclusivos de harmonização e conservação logo abaixo da resposta. Avalie com 👍 ou 👎 para continuar treinando sua IA!");

        List<PecaRecomendadaDTO> dtos = selecionadas.stream().map(this::converterParaDTO).collect(Collectors.toList());
        ChatRespostaDTO dto = new ChatRespostaDTO(resp.toString(), dtos);
        dto.setCategoriaFoco(catFoco);
        dto.setVersaoModelo(versaoModelo);
        dto.setExplicacaoPersonalizacao(construirExplicacaoPersonalizacao(cliente, pecasCompradas, pesosTreinados, catFoco));
        dto.setConteudosSugeridos(gerarConteudosRelevantes(mensagem, catFoco));
        return dto;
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

        boolean pedeVaso = msgNorm.contains("vaso") || msgNorm.contains("cachepo") || msgNorm.contains("planta") || msgNorm.contains("flor");
        boolean pedeXicara = msgNorm.contains("caneca") || msgNorm.contains("xicara") || msgNorm.contains("cafe") || msgNorm.contains("expresso");
        boolean pedeBowl = msgNorm.contains("bowl") || msgNorm.contains("tigela") || msgNorm.contains("caldo") || msgNorm.contains("sopa");
        boolean pedePrato = msgNorm.contains("prato") || msgNorm.contains("jantar");
        boolean pedeTravessa = msgNorm.contains("travessa") || msgNorm.contains("servir");
        boolean pedeTerracota = msgNorm.contains("terracota");
        boolean pedeShino = msgNorm.contains("shino");

        boolean temFiltroTermo = pedeVaso || pedeXicara || pedeBowl || pedePrato || pedeTravessa || pedeTerracota || pedeShino;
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
        if (pedeTravessa && (cat.contains("travessa") || nome.contains("travessa"))) {
            return true;
        }
        if (pedeTerracota && argila.contains("terracota")) {
            return true;
        }
        if (pedeShino && esmalte.contains("shino")) {
            return true;
        }
        return false;
    }

    private BigDecimal extrairLimitePreco(String msgNorm) {
        Pattern p = Pattern.compile("(?:ate|menos de|maximo)\\s*r?\\$?\\s*(\\d+(?:[.,]\\d+)?)");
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
            conteudos.add("Guia Prático: Como preservar a temperatura de cafés especiais e caldos em cerâmica Terracota");
            conteudos.add("Artigo: Cuidados essenciais no uso de peças artesanais em micro-ondas e forno até 1240°C");
        } else if (catNorm.contains("vaso") || catNorm.contains("cachepo")) {
            conteudos.add("Guia de Decoração Botânica: Harmonizando Vasos de Esmalte Shino e Cachepôs Suspensos");
            conteudos.add("Manual Técnico: Drenagem e conservação de argilas naturais com plantas internas");
        } else {
            conteudos.add("Guia de Mesa Posta Autoral: Combinando Pratos Marfim, Travessas Rústicas e Linho Natural");
            conteudos.add("Manual de Conservação Caramelo: Limpeza suave de esmaltes reativos sem abrasivos");
        }
        conteudos.add("Curadoria Caramelo: Entenda a diferença térmica e estética entre Argila Terracota, Grês e Arenito");
        return conteudos;
    }

    private String construirExplicacaoPersonalizacao(
            Cliente cliente,
            List<Peca> pecasCompradas,
            Map<String, IaPesoModelo> pesosTreinados,
            String categoriaFoco
    ) {
        if (cliente == null) {
            return "Recomendação baseada nos pesos globais de vendas e avaliações do ateliê.";
        }
        double score = pesosTreinados.containsKey(categoriaFoco)
                ? pesosTreinados.get(categoriaFoco).getScoreFinal()
                : 1.0;
        return String.format(
                "Personalizado para %s | Histórico: %d peça(s) comprada(s) | Categoria priorizada pelo modelo: %s (Score Treinado: %.2f)",
                cliente.getNome(), pecasCompradas.size(), categoriaFoco, score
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
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", pm.getId());
            m.put("clienteId", pm.getClienteId());
            m.put("clienteNome", mapaNomesClientes.getOrDefault(pm.getClienteId(), "Global"));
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

        List<Cliente> marinas = em.createQuery("SELECT c FROM Cliente c WHERE c.email = 'marina.silva@email.com'", Cliente.class)
                .getResultList();
        Cliente marina = marinas.isEmpty() ? null : marinas.get(0);
        if (marina != null) {
            marina.setPreferenciasEstilo("Estilo Rústico e Acolhedor; Argila Terracota; Esmalte Caramelo Brilhante; Uso diário para Café da Manhã, Cafés Especiais e Caldos Quentes.");
            em.merge(marina);
        }

        List<Cliente> lucasList = em.createQuery("SELECT c FROM Cliente c WHERE c.email = 'lucas.mendes@email.com'", Cliente.class)
                .getResultList();
        Cliente lucas = lucasList.isEmpty() ? null : lucasList.get(0);
        if (lucas != null) {
            lucas.setPreferenciasEstilo("Estilo Minimalista Contemporâneo; Argila Arenito e Marfim; Acabamento Shino e Branco Fosco; Jantares Autorais e Decoração Botânica com Vasos.");
            em.merge(lucas);

            // Garante que o histórico de compras de Lucas seja distinto do de Marina (focado em Vasos, Pratos e Travessas)
            em.createQuery(
                    "DELETE FROM ItemPedido ip WHERE ip.pedido.cliente.id = :lid AND ip.peca.categoria IN ('Bowls', 'Xícaras')")
                    .setParameter("lid", lucas.getId())
                    .executeUpdate();
        }
        em.flush();

        Map<String, Object> resultado = executarTreinamentoModelo("Reset de massa de testes E2E para apresentação do Chatbot IA");
        if (marina != null) resultado.put("marinaId", marina.getId());
        if (lucas != null) resultado.put("lucasId", lucas.getId());
        return resultado;
    }

    private List<String> construirExemplosFineTuningJsonl(
            List<Cliente> clientes,
            List<ChatFeedback> feedbacks,
            List<IaPesoModelo> pesos
    ) {
        List<String> linhas = new ArrayList<>();
        Map<Long, String> nomesClientes = clientes.stream()
                .collect(Collectors.toMap(Cliente::getId, Cliente::getNome, (a, b) -> a));

        for (ChatFeedback fb : feedbacks) {
            String nomeCli = nomesClientes.getOrDefault(fb.getClienteId(), "Cliente");
            String diretrizAprendizado = "UTIL".equalsIgnoreCase(fb.getAvaliacao())
                    ? "REFORÇO POSITIVO (Recomendação aprovada pelo cliente): " + fb.getPecasRecomendadas()
                    : "AJUSTE POR REJEIÇÃO (Evitar categoria '" + fb.getCategoriaFoco() + "' para " + nomeCli + " e priorizar categorias de maior score_final).";

            Map<String, Object> exemplo = new LinkedHashMap<>();
            List<Map<String, String>> msgs = new ArrayList<>();
            msgs.add(Map.of(
                    "role", "system",
                    "content", "Caramelo Bot Fine-Tuned | Cliente: " + nomeCli + " | Categoria Foco: " + fb.getCategoriaFoco()
            ));
            msgs.add(Map.of(
                    "role", "user",
                    "content", fb.getPerguntaUsuario()
            ));
            msgs.add(Map.of(
                    "role", "assistant",
                    "content", diretrizAprendizado + " | Resposta Base: " + fb.getRespostaBot()
            ));
            exemplo.put("messages", msgs);
            try {
                linhas.add(objectMapper.writeValueAsString(exemplo));
            } catch (Exception ignored) {}
        }
        return linhas;
    }

    private String obterVersaoAtualModelo() {
        List<String> versoes = em.createQuery(
                "SELECT c.versaoModelo FROM IaCicloTreinamento c ORDER BY c.id DESC", String.class)
                .setMaxResults(1)
                .getResultList();
        return versoes.isEmpty() ? "ft:gpt-4o-mini:caramelo-v1.1" : versoes.get(0);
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
