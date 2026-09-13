CREATE TABLE cupons (
    id BIGSERIAL PRIMARY KEY,
    data_cadastro TIMESTAMP NOT NULL,
    codigo VARCHAR(100) NOT NULL UNIQUE,
    tipo VARCHAR(50) NOT NULL, -- 'PROMOCIONAL' ou 'TROCA'
    valor NUMERIC(10, 2) NOT NULL,
    ativo BOOLEAN NOT NULL DEFAULT TRUE,
    cliente_id BIGINT,
    data_validade DATE,
    CONSTRAINT fk_cupons_cliente FOREIGN KEY (cliente_id) REFERENCES clientes(id) ON DELETE SET NULL
);

CREATE TABLE pedidos (
    id BIGSERIAL PRIMARY KEY,
    data_cadastro TIMESTAMP NOT NULL,
    codigo_pedido VARCHAR(100) NOT NULL UNIQUE,
    cliente_id BIGINT NOT NULL,
    data_pedido TIMESTAMP NOT NULL,
    status VARCHAR(50) NOT NULL,
    valor_subtotal NUMERIC(10, 2) NOT NULL,
    valor_frete NUMERIC(10, 2) NOT NULL,
    valor_desconto NUMERIC(10, 2) NOT NULL DEFAULT 0.00,
    valor_total NUMERIC(10, 2) NOT NULL,
    cupom_promocional_id BIGINT,
    endereco_entrega_id BIGINT,
    CONSTRAINT fk_pedidos_cliente FOREIGN KEY (cliente_id) REFERENCES clientes(id),
    CONSTRAINT fk_pedidos_cupom FOREIGN KEY (cupom_promocional_id) REFERENCES cupons(id)
);

CREATE TABLE pedido_itens (
    id BIGSERIAL PRIMARY KEY,
    data_cadastro TIMESTAMP NOT NULL,
    pedido_id BIGINT NOT NULL,
    peca_id BIGINT NOT NULL,
    quantidade INTEGER NOT NULL,
    valor_unitario NUMERIC(10, 2) NOT NULL,
    valor_total NUMERIC(10, 2) NOT NULL,
    CONSTRAINT fk_pedido_itens_pedido FOREIGN KEY (pedido_id) REFERENCES pedidos(id) ON DELETE CASCADE,
    CONSTRAINT fk_pedido_itens_peca FOREIGN KEY (peca_id) REFERENCES pecas(id)
);

CREATE TABLE pedido_pagamentos (
    id BIGSERIAL PRIMARY KEY,
    data_cadastro TIMESTAMP NOT NULL,
    pedido_id BIGINT NOT NULL,
    forma_pagamento VARCHAR(50) NOT NULL, -- 'CARTAO' ou 'CUPOM_TROCA'
    cartao_id BIGINT,
    cupom_troca_id BIGINT,
    valor_pago NUMERIC(10, 2) NOT NULL,
    CONSTRAINT fk_pedido_pagamentos_pedido FOREIGN KEY (pedido_id) REFERENCES pedidos(id) ON DELETE CASCADE,
    CONSTRAINT fk_pedido_pagamentos_cartao FOREIGN KEY (cartao_id) REFERENCES cartoes_credito(id),
    CONSTRAINT fk_pedido_pagamentos_cupom FOREIGN KEY (cupom_troca_id) REFERENCES cupons(id)
);

-- Inserir alguns cupons iniciais para testes
INSERT INTO cupons (data_cadastro, codigo, tipo, valor, ativo, data_validade)
VALUES 
(NOW(), 'BEMVINDO10', 'PROMOCIONAL', 10.00, TRUE, '2027-12-31'),
(NOW(), 'CARAMELO20', 'PROMOCIONAL', 20.00, TRUE, '2027-12-31'),
(NOW(), 'TROCA-100', 'TROCA', 100.00, TRUE, '2027-12-31');
