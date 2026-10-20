-- =================================================================================
-- Migration V12: Preferências do Cliente, Históricos Distintos (Marina vs Lucas),
-- Tabela de Feedbacks do Chatbot (chat_feedbacks), Pesos Treinados (ia_pesos_modelo)
-- e Ciclos de Treinamento / Fine-Tuning JSONL (ia_ciclos_treinamento) - RNF0044/RNF0047
-- =================================================================================

-- 1. Adicionar coluna de preferências declaradas do cliente (Critério 3.e)
ALTER TABLE clientes ADD COLUMN IF NOT EXISTS preferencias_estilo TEXT;

UPDATE clientes
SET preferencias_estilo = 'Estilo Rústico Terracota • Café da Manhã & Caldos • Acabamento Fosco • Uso diário em Forno e Micro-ondas'
WHERE email = 'marina.silva@email.com';

UPDATE clientes
SET preferencias_estilo = 'Estilo Minimalista & Oriental Shino • Jantar Sofisticado & Decoração Escultural • Argila Arenito e Shino Craquelado'
WHERE email = 'lucas.mendes@email.com';

UPDATE clientes
SET preferencias_estilo = 'Mesa Posta Vibrante & Receber Amigos • Travessas de Servir e Pratos Esmaltados Brilhantes'
WHERE email = 'beatriz.rocha@email.com';

-- 2. Criar histórico de compras distinto para o Cliente 2 (Lucas Mendes Oliveira)
-- Marina Silva (Cliente 1) já possui histórico focado em Bowls Terracota e Xícaras de Café.
-- Lucas Mendes (Cliente 2) terá histórico focado em Vasos Esculturais, Pratos Rasos Arenito/Marfim e Travessas de Jantar.
DO $$
DECLARE
    v_lucas_id BIGINT;
    v_lucas_end_id BIGINT;
    v_lucas_cartao_id BIGINT;
    v_ped_lucas1 BIGINT;
    v_ped_lucas2 BIGINT;
BEGIN
    SELECT id INTO v_lucas_id FROM clientes WHERE email = 'lucas.mendes@email.com' LIMIT 1;
    IF v_lucas_id IS NOT NULL THEN
        SELECT id INTO v_lucas_end_id FROM enderecos WHERE cliente_id = v_lucas_id LIMIT 1;
        SELECT id INTO v_lucas_cartao_id FROM cartoes_credito WHERE cliente_id = v_lucas_id LIMIT 1;

        IF NOT EXISTS (SELECT 1 FROM pedidos WHERE codigo_pedido = 'PED-LUCAS-HIST-001') THEN
            INSERT INTO pedidos (data_cadastro, codigo_pedido, cliente_id, data_pedido, status, valor_subtotal, valor_frete, valor_desconto, valor_total, endereco_entrega_id)
            VALUES ('2026-08-18 19:20:00', 'PED-LUCAS-HIST-001', v_lucas_id, '2026-08-18 19:20:00', 'ENTREGUE', 443.00, 25.00, 0.00, 468.00, v_lucas_end_id)
            RETURNING id INTO v_ped_lucas1;

            -- Itens comprados por Lucas: Vaso Ânfora Escultural (Shino, id 16), Prato Raso Argila Arenito (id 5), Prato de Pão Orgânico Marfim (id 8)
            INSERT INTO pedido_itens (data_cadastro, pedido_id, peca_id, quantidade, valor_unitario, valor_total, quantidade_troca) VALUES
            ('2026-08-18 19:20:00', v_ped_lucas1, 16, 1, 195.00, 195.00, 0),
            ('2026-08-18 19:20:00', v_ped_lucas1, 5, 2, 78.00, 156.00, 0),
            ('2026-08-18 19:20:00', v_ped_lucas1, 8, 2, 44.00, 88.00, 0);

            INSERT INTO pedido_pagamentos (data_cadastro, pedido_id, forma_pagamento, cartao_id, valor_pago) VALUES
            ('2026-08-18 19:20:00', v_ped_lucas1, 'CARTAO', v_lucas_cartao_id, 468.00);
        END IF;

        IF NOT EXISTS (SELECT 1 FROM pedidos WHERE codigo_pedido = 'PED-LUCAS-HIST-002') THEN
            INSERT INTO pedidos (data_cadastro, codigo_pedido, cliente_id, data_pedido, status, valor_subtotal, valor_frete, valor_desconto, valor_total, endereco_entrega_id)
            VALUES ('2026-09-22 20:10:00', 'PED-LUCAS-HIST-002', v_lucas_id, '2026-09-22 20:10:00', 'ENTREGUE', 255.00, 25.00, 0.00, 280.00, v_lucas_end_id)
            RETURNING id INTO v_ped_lucas2;

            -- Itens comprados por Lucas: Vaso Solitário Areia & Cal (Arenito, id 13), Travessa Retangular Fornada (Grés, id 17)
            INSERT INTO pedido_itens (data_cadastro, pedido_id, peca_id, quantidade, valor_unitario, valor_total, quantidade_troca) VALUES
            ('2026-09-22 20:10:00', v_ped_lucas2, 13, 1, 120.00, 120.00, 0),
            ('2026-09-22 20:10:00', v_ped_lucas2, 17, 1, 135.00, 135.00, 0);

            INSERT INTO pedido_pagamentos (data_cadastro, pedido_id, forma_pagamento, cartao_id, valor_pago) VALUES
            ('2026-09-22 20:10:00', v_ped_lucas2, 'CARTAO', v_lucas_cartao_id, 280.00);
        END IF;
    END IF;
END $$;

-- 3. Tabela de Feedbacks de Respostas do Chatbot (Critério 3.d e 4.d)
CREATE TABLE IF NOT EXISTS chat_feedbacks (
    id BIGSERIAL PRIMARY KEY,
    data_cadastro TIMESTAMP NOT NULL DEFAULT NOW(),
    cliente_id BIGINT REFERENCES clientes(id) ON DELETE SET NULL,
    pergunta_usuario TEXT NOT NULL,
    resposta_bot TEXT NOT NULL,
    pecas_recomendadas_ids VARCHAR(255),
    avaliacao VARCHAR(20) NOT NULL, -- 'UTIL' ou 'NAO_UTIL'
    comentario TEXT,
    incorporado_treinamento BOOLEAN NOT NULL DEFAULT TRUE
);

-- 4. Tabela de Pesos Aprendidos pelo Modelo de Recomendação (Critério 3.c e 4.e)
CREATE TABLE IF NOT EXISTS ia_pesos_modelo (
    id BIGSERIAL PRIMARY KEY,
    data_cadastro TIMESTAMP NOT NULL DEFAULT NOW(),
    peca_id BIGINT NOT NULL REFERENCES pecas(id) ON DELETE CASCADE,
    cliente_id BIGINT REFERENCES clientes(id) ON DELETE CASCADE,
    vendas_contabilizadas INTEGER NOT NULL DEFAULT 0,
    feedbacks_uteis INTEGER NOT NULL DEFAULT 0,
    feedbacks_nao_uteis INTEGER NOT NULL DEFAULT 0,
    peso_calculado NUMERIC(10, 2) NOT NULL DEFAULT 1.00
);

-- 5. Tabela de Histórico de Treinamentos e Dataset Fine-Tuning JSONL (Critério 3.c, 4.e e Cenário 8)
CREATE TABLE IF NOT EXISTS ia_ciclos_treinamento (
    id BIGSERIAL PRIMARY KEY,
    data_cadastro TIMESTAMP NOT NULL DEFAULT NOW(),
    versao_modelo VARCHAR(100) NOT NULL,
    modelo_base VARCHAR(100) NOT NULL,
    total_vendas_processadas INTEGER NOT NULL DEFAULT 0,
    total_feedbacks_uteis INTEGER NOT NULL DEFAULT 0,
    total_feedbacks_nao_uteis INTEGER NOT NULL DEFAULT 0,
    total_exemplos_jsonl INTEGER NOT NULL DEFAULT 0,
    resumo_pesos TEXT,
    dataset_jsonl TEXT
);

-- 6. Massa inicial de Feedbacks dos Clientes para Treinamento / Ajuste Fino (Item 5)
DO $$
DECLARE
    v_marina_id BIGINT;
    v_lucas_id BIGINT;
BEGIN
    SELECT id INTO v_marina_id FROM clientes WHERE email = 'marina.silva@email.com' LIMIT 1;
    SELECT id INTO v_lucas_id FROM clientes WHERE email = 'lucas.mendes@email.com' LIMIT 1;

    IF NOT EXISTS (SELECT 1 FROM chat_feedbacks LIMIT 1) THEN
        INSERT INTO chat_feedbacks (data_cadastro, cliente_id, pergunta_usuario, resposta_bot, pecas_recomendadas_ids, avaliacao, comentario, incorporado_treinamento) VALUES
        ('2026-09-15 10:15:00', v_marina_id, 'O que combina com as peças que já comprei para o café da manhã?',
         'Para harmonizar com seu Bowl Terracota Rústico e Caneca Cacau, recomendo o Prato de Sobremesa Terracota e a Xícara de Café Espresso Rústica.',
         '6,10,11', 'UTIL', 'Adorei a combinação em terracota fosca!', TRUE),

        ('2026-09-20 14:40:00', v_marina_id, 'Quero uma petisqueira ou travessa rústica em terracota',
         'A Petisqueira Tripla Artesanal em argila Terracota é perfeita para complementar sua coleção rústica e vai ao forno e micro-ondas.',
         '20,6,1', 'UTIL', 'Exatamente o estilo que eu buscava.', TRUE),

        ('2026-09-25 16:00:00', v_marina_id, 'Me sugira peças para o dia a dia',
         'Separei o Vaso Ânfora Escultural em argila Shino para decoração.',
         '16', 'NAO_UTIL', 'Prefiro utensílios utilitários de mesa em terracota do que vasos grandes.', TRUE),

        ('2026-09-28 19:30:00', v_lucas_id, 'O que combina com minhas compras anteriores para jantar e decoração?',
         'Com base no seu Vaso Ânfora Escultural Shino e Prato Raso Arenito, recomendo o Bowl Profundo Argila Shino e a Xícara de Chá Japonesa Shino com esmalte craquelado.',
         '4,12,19', 'UTIL', 'Excelente recomendação, adoro cerâmica oriental Shino.', TRUE),

        ('2026-10-02 20:15:00', v_lucas_id, 'Preciso de uma travessa elegante para servir no jantar',
         'O Prato de Servir Redondo Rústico em Arenito e a Travessa Retangular Fornada harmonizam perfeitamente com seus pratos rasos.',
         '19,17,5', 'UTIL', 'Combinou perfeitamente com minha mesa posta minimalista.', TRUE),

        ('2026-10-05 11:00:00', v_lucas_id, 'Sugestão de peça para minha sala de jantar',
         'Sugiro a Caneca Artesanal Cacau em argila tabaco.',
         '9', 'NAO_UTIL', 'Prefiro linhas minimalistas em argila clara ou Shino.', TRUE);
    END IF;
END $$;
