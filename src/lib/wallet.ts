/* Minimal EIP-1193 wallet bridging for "pay from your own wallet".
   No SDK: we only need chain switching plus one signed transfer, so the
   provider object the extension injects is enough. */

export interface Eip1193Provider {
  request: (args: { method: string; params?: unknown[] | Record<string, unknown> }) => Promise<unknown>;
  on?: (event: string, handler: (...args: unknown[]) => void) => void;
  removeListener?: (event: string, handler: (...args: unknown[]) => void) => void;
}

declare global {
  interface Window {
    ethereum?: Eip1193Provider & { providers?: Eip1193Provider[]; isTrust?: boolean; isMetaMask?: boolean };
    trustwallet?: Eip1193Provider;
  }
}

export interface EvmChain {
  id: number;
  name: string;
  symbol: string;
  rpc: string;
  explorer: string;
}

const ETHEREUM: EvmChain = {
  id: 1,
  name: 'Ethereum',
  symbol: 'ETH',
  rpc: 'https://cloudflare-eth.com',
  explorer: 'https://etherscan.io',
};

const EVM_CHAIN_BY_NETWORK: Record<string, EvmChain> = {
  eth: ETHEREUM,
  erc20: ETHEREUM,
  bep20: { id: 56, name: 'BNB Chain', symbol: 'BNB', rpc: 'https://bsc-dataseed.binance.org', explorer: 'https://bscscan.com' },
  polygon: { id: 137, name: 'Polygon', symbol: 'POL', rpc: 'https://polygon-rpc.com', explorer: 'https://polygonscan.com' },
  arbitrum: { id: 42161, name: 'Arbitrum', symbol: 'ETH', rpc: 'https://arb1.arbitrum.io/rpc', explorer: 'https://arbiscan.io' },
  base: { id: 8453, name: 'Base', symbol: 'ETH', rpc: 'https://mainnet.base.org', explorer: 'https://basescan.org' },
  optimism: { id: 10, name: 'Optimism', symbol: 'ETH', rpc: 'https://mainnet.optimism.io', explorer: 'https://optimistic.etherscan.io' },
  'avax-c': { id: 43114, name: 'Avalanche', symbol: 'AVAX', rpc: 'https://api.avax.network/ext/bc/C/rpc', explorer: 'https://snowtrace.io' },
  linea: { id: 59144, name: 'Linea', symbol: 'ETH', rpc: 'https://rpc.linea.build', explorer: 'https://lineascan.build' },
  bera: { id: 80094, name: 'Berachain', symbol: 'BERA', rpc: 'https://rpc.berachain.com', explorer: 'https://berascan.com' },
};

/* Token contracts for the coins worth paying from a wallet, keyed by PayGate
   coin id. Anything missing falls back to scan-or-copy. */
const TOKENS: Record<string, { address: string; decimals: number }> = {
  'erc20/usdt': { address: '0xdAC17F958D2ee523a2206206994597C13D831ec7', decimals: 6 },
  'erc20/usdc': { address: '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48', decimals: 6 },
  'erc20/dai': { address: '0x6B175474E89094C44Da98b954EedeAC495271d0F', decimals: 18 },
  'bep20/usdt': { address: '0x55d398326f99059fF775485246999027B3197955', decimals: 18 },
  'bep20/usdc': { address: '0x8AC76a51cc950d9822D68b83fE1Ad97B32Cd580d', decimals: 18 },
  'polygon/usdt': { address: '0xc2132D05D31c914a87C6611C10748AEb04B58e8F', decimals: 6 },
  'polygon/usdc': { address: '0x3c499c542cEF5E3811e1192ce70d8cC03d5c3359', decimals: 6 },
  'arbitrum/usdt': { address: '0xFd086bC7CD5C481DCC9C85ebE478A1C0b69FCbb9', decimals: 6 },
  'optimism/usdt': { address: '0x94b008aA00579c1307B0EF2c499aD98a8ce58e58', decimals: 6 },
  'base/usdc': { address: '0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913', decimals: 6 },
  'avax-c/usdt': { address: '0x9702230A8Ea53601f5cD2dc00fDBc13d4dF4A8c7', decimals: 6 },
};

const NATIVE_DECIMALS = 18;

export interface WalletPayment {
  chain: EvmChain;
  token?: { address: string; decimals: number };
}

interface ProviderDetail {
  info?: { name?: string; rdns?: string };
  provider?: Eip1193Provider;
}

/* EIP-6963 lets every installed wallet announce itself, which is the only
   reliable way to see them when several extensions fight over `window.ethereum`. */
const announced: Array<{ name: string; provider: Eip1193Provider }> = [];

if (typeof window !== 'undefined') {
  window.addEventListener('eip6963:announceProvider', (event) => {
    const detail = (event as CustomEvent<ProviderDetail>).detail;
    if (!detail?.provider) return;
    const name = `${detail.info?.name || ''} ${detail.info?.rdns || ''}`.toLowerCase();
    if (!announced.some((a) => a.provider === detail.provider)) {
      announced.push({ name, provider: detail.provider });
    }
  });
  window.dispatchEvent(new Event('eip6963:requestProvider'));
}

export function detectProvider(): Eip1193Provider | null {
  if (typeof window === 'undefined') return null;
  const preferred = announced.find((a) => a.name.includes('trust')) || announced[0];
  if (preferred) return preferred.provider;
  const injected = window.trustwallet || window.ethereum;
  if (!injected) return null;
  if (injected.providers?.length) {
    return injected.providers.find((p) => (p as { isTrust?: boolean }).isTrust) || injected.providers[0];
  }
  return injected;
}

/* Extensions inject after first paint often enough that a click can beat them,
   so give announcements a short window before declaring "no wallet". */
export async function resolveProvider(timeout = 700): Promise<Eip1193Provider | null> {
  const immediate = detectProvider();
  if (immediate) return immediate;
  if (typeof window === 'undefined') return null;

  return new Promise((resolve) => {
    const finish = () => {
      window.clearTimeout(timer);
      window.removeEventListener('eip6963:announceProvider', finish);
      resolve(detectProvider());
    };
    const timer = window.setTimeout(finish, timeout);
    window.addEventListener('eip6963:announceProvider', finish);
    window.dispatchEvent(new Event('eip6963:requestProvider'));
  });
}

export function walletPaymentFor(coinId: string, network: string): WalletPayment | null {
  const chain = EVM_CHAIN_BY_NETWORK[network];
  if (!chain) return null;
  const token = TOKENS[coinId];
  // Native coins keep the plain network id (eth, ...); tokens are network/ticker.
  if (!token && coinId.includes('/')) return null;
  return { chain, token };
}

export function explorerTxUrl(chain: EvmChain, hash: string): string {
  return `${chain.explorer}/tx/${hash}`;
}

function toUnits(amount: number, decimals: number): bigint {
  const [whole, fraction = ''] = amount.toFixed(decimals).split('.');
  const padded = (fraction + '0'.repeat(decimals)).slice(0, decimals);
  return BigInt(whole || '0') * 10n ** BigInt(decimals) + BigInt(padded || '0');
}

/* One smallest unit on top, so float rounding can never make us underpay the
   exact amount the gateway is watching for. */
function payUnits(amount: number, decimals: number): bigint {
  return toUnits(amount, decimals) + 1n;
}

function hex(value: bigint): string {
  return `0x${value.toString(16)}`;
}

function padWord(value: string): string {
  return value.replace(/^0x/, '').toLowerCase().padStart(64, '0');
}

function transferData(to: string, units: bigint): string {
  return `0xa9059cbb${padWord(to)}${padWord(units.toString(16))}`;
}

export async function requestAccounts(provider: Eip1193Provider, silent = false): Promise<string[]> {
  const method = silent ? 'eth_accounts' : 'eth_requestAccounts';
  const accounts = (await provider.request({ method })) as string[];
  return Array.isArray(accounts) ? accounts : [];
}

export async function currentChainId(provider: Eip1193Provider): Promise<number | null> {
  try {
    const id = (await provider.request({ method: 'eth_chainId' })) as string;
    return Number.parseInt(id, 16);
  } catch {
    return null;
  }
}

export async function ensureChain(provider: Eip1193Provider, chain: EvmChain): Promise<void> {
  const active = await currentChainId(provider);
  if (active === chain.id) return;
  try {
    await provider.request({
      method: 'wallet_switchEthereumChain',
      params: [{ chainId: `0x${chain.id.toString(16)}` }],
    });
  } catch (error) {
    const code = (error as { code?: number }).code;
    if (code !== 4902) throw error;
    await provider.request({
      method: 'wallet_addEthereumChain',
      params: [
        {
          chainId: `0x${chain.id.toString(16)}`,
          chainName: chain.name,
          nativeCurrency: { name: chain.symbol, symbol: chain.symbol, decimals: 18 },
          rpcUrls: [chain.rpc],
          blockExplorerUrls: [chain.explorer],
        },
      ],
    });
  }
}

export async function signWalletLink(provider: Eip1193Provider, address: string, chainId: number): Promise<{
  message: string;
  signature: string;
}> {
  const message = [
    'SquidCloud wallet link',
    '',
    `Address: ${address.toLowerCase()}`,
    `Chain: ${chainId}`,
    `Issued: ${new Date().toISOString()}`,
    'Signing links this wallet for faster checkout. It moves no funds.',
  ].join('\n');
  const signature = (await provider.request({
    method: 'personal_sign',
    params: [message, address],
  })) as string;
  return { message, signature };
}

export interface SendResult {
  hash: string;
  chain: EvmChain;
  from: string;
}

export async function sendFromWallet(
  provider: Eip1193Provider,
  payment: WalletPayment,
  to: string,
  amountCoin: number,
): Promise<SendResult> {
  const accounts = await requestAccounts(provider, false);
  const from = accounts[0];
  if (!from) throw new Error('No wallet account was shared.');
  await ensureChain(provider, payment.chain);

  const tx = payment.token
    ? {
        from,
        to: payment.token.address,
        value: '0x0',
        data: transferData(to, payUnits(amountCoin, payment.token.decimals)),
      }
    : {
        from,
        to,
        value: hex(payUnits(amountCoin, NATIVE_DECIMALS)),
      };

  const hash = (await provider.request({
    method: 'eth_sendTransaction',
    params: [tx],
  })) as string;
  if (!hash) throw new Error('The wallet did not return a transaction hash.');
  return { hash, chain: payment.chain, from };
}
