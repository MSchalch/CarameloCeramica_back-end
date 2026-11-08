-- =================================================================================
-- Migration V13: Alinha o schema JPA de chat_feedbacks, ia_pesos_modelo e
-- ia_ciclos_treinamento com as entidades de domínio e popula feedbacks iniciais
-- =================================================================================

DROP TABLE IF EXISTS chat_feedbacks CASCADE;
DROP TABLE IF EXISTS ia_pesos_modelo CASCADE;
DROP TABLE IF EXISTS ia_ciclos_treinamento CASCADE;

CREATE TABLE chat_feedbacks (
    id BIGSERIAL PRIMARY KEY,
    data_cadastro TIMESTAMP NOT NULL DEFAULT NOW(),
    cliente_id BIGINT,
    pergunta_usuario TEXT NOT NULL,
    resposta_bot TEXT NOT NULL,
    pecas_recomendadas TEXT,
    categoria_foco VARCHAR(150),
    avaliacao VARCHAR(20) NOT NULL,
    comentario TEXT,
    incorporado_treinamento BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE TABLE ia_pesos_modelo (
    id BIGSERIAL PRIMARY KEY,
    data_cadastro TIMESTAMP NOT NULL DEFAULT NOW(),
    cliente_id BIGINT,
    categoria_nome VARCHAR(150) NOT NULL,
    peso_vendas DOUBLE PRECISION NOT NULL DEFAULT 1.0,
    peso_feedback DOUBLE PRECISION NOT NULL DEFAULT 0.0,
    score_final DOUBLE PRECISION NOT NULL DEFAULT 1.0,
    total_vendas_contabilizadas INTEGER NOT NULL DEFAULT 0,
    feedbacks_positivos INTEGER NOT NULL DEFAULT 0,
    feedbacks_negativos INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE ia_ciclos_treinamento (
    id BIGSERIAL PRIMARY KEY,
    data_cadastro TIMESTAMP NOT NULL DEFAULT NOW(),
    versao_modelo VARCHAR(100) NOT NULL,
    total_vendas_processadas INTEGER NOT NULL DEFAULT 0,
    total_feedbacks_processados INTEGER NOT NULL DEFAULT 0,
    exemplos_jsonl_gerados INTEGER NOT NULL DEFAULT 0,
    resumo_ajuste TEXT
);

DO $$
DECLARE
    v_marina_id BIGINT;
    v_lucas_id BIGINT;
BEGIN
    SELECT id INTO v_marina_id FROM clientes WHERE email = 'marina.silva@email.com' LIMIT 1;
    SELECT id INTO v_lucas_id FROM clientes WHERE email = 'lucas.mendes@email.com' LIMIT 1;

    INSERT INTO chat_feedbacks (data_cadastro, cliente_id, pergunta_usuario, resposta_bot, pecas_recomendadas, categoria_foco, avaliacao, comentario, incorporado_treinamento) VALUES
    ('2026-09-15 10:15:00', v_marina_id, 'O que combina com as peças que já comprei para o café da manhã?',
     'Para harmonizar com seu histórico em argila Terracota, recomendo a Xícara de Café Espresso Rústica e a Caneca Artesanal Cacau.',
     'Xícara de Café Espresso Rústica, Caneca Artesanal Cacau', 'Xícaras', 'UTIL', 'Adorei as xícaras rústicas para café!', TRUE),

    ('2026-09-18 11:20:00', v_marina_id, 'Quero mais xícaras artesanais para café expresso',
     'A Caneca Rústica Café & Mel e a Xícara de Café Espresso Rústica são perfeitas para o seu perfil.',
     'Caneca Rústica Café & Mel, Xícara de Café Espresso Rústica', 'Xícaras', 'UTIL', 'Excelente recomendação de xícaras.', TRUE),

    ('2026-09-20 14:40:00', v_marina_id, 'Sugestão de tigela ou bowl para caldos quentes',
     'O Bowl Terracota Rústico mantém a temperatura ideal e pode ir ao forno e micro-ondas.',
     'Bowl Terracota Rústico', 'Bowls', 'UTIL', 'Exatamente o estilo que eu buscava.', TRUE),

    ('2026-09-25 16:00:00', v_marina_id, 'Me sugira peças para o dia a dia',
     'Separei o Vaso Ânfora Escultural para decoração.',
     'Vaso Ânfora Escultural', 'Vasos', 'NAO_UTIL', 'Prefiro xícaras e bowls utilitários de mesa em vez de vasos.', TRUE),

    ('2026-09-28 19:30:00', v_lucas_id, 'O que combina com minhas compras anteriores para decoração e jantar?',
     'Com base no seu Vaso Ânfora Escultural e Vaso Solitário Areia & Cal, recomendo o Cachepô Redondo Salmão Suave.',
     'Cachepô Redondo Salmão Suave, Vaso Ânfora Escultural', 'Vasos', 'UTIL', 'Excelente recomendação, adoro vasos esculturais e Shino.', TRUE),

    ('2026-10-02 20:15:00', v_lucas_id, 'Preciso de vasos minimalistas para minha sala',
     'O Vaso Solitário Areia & Cal e o Vaso Ânfora Escultural harmonizam perfeitamente com seu estilo minimalista.',
     'Vaso Solitário Areia & Cal, Vaso Ânfora Escultural', 'Vasos', 'UTIL', 'Combinou perfeitamente com minha decoração.', TRUE),

    ('2026-10-05 11:00:00', v_lucas_id, 'Sugestão de peça para minha sala de jantar',
     'Sugiro a Caneca Artesanal Cacau em argila tabaco.',
     'Caneca Artesanal Cacau', 'Xícaras', 'NAO_UTIL', 'Não busco xícaras, prefiro vasos decorativos e pratos minimalistas.', TRUE);
END $$;
