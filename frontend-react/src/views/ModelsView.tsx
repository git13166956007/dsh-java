import { useEffect, useState } from "react";
import { Check, Cpu, Plus, Trash2, Zap } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { Textarea } from "@/components/ui/textarea";
import { PageEmpty } from "@/components/PageEmpty";
import { PageHeader } from "@/components/PageHeader";
import { ResourceGrid } from "@/components/ResourceGrid";
import { Badge } from "@/components/ui/badge";
import { api, type ModelSummary } from "@/utils/api";
import { ConfirmDialog, PromptDialog } from "@/components/ConfirmDialog";

const emptyForm = {
  name: "",
  provider: "openai_compatible",
  baseUrl: "https://api.deepseek.com",
  model: "",
  apiKey: "",
  contextWindow: 128000,
  enabled: true,
  active: false,
  supportsTools: true,
  supportsStreaming: true,
  supportsVision: false,
  timeoutSeconds: 120,
  requestOptionsJson: "",
  inputPricePerMillionTokens: "",
  outputPricePerMillionTokens: "",
};

export default function ModelsView() {
  const [items, setItems] = useState<ModelSummary[]>([]);
  const [loading, setLoading] = useState(true);
  const [showForm, setShowForm] = useState(false);
  const [editingId, setEditingId] = useState<string | null>(null);
  const [form, setForm] = useState(emptyForm);
  const [error, setError] = useState("");
  const [testingId, setTestingId] = useState<string | null>(null);
  const [testing, setTesting] = useState<ModelSummary | null>(null);
  const [testKey, setTestKey] = useState("");
  const [notice, setNotice] = useState("");
  const [deleteTarget, setDeleteTarget] = useState<ModelSummary | null>(null);

  useEffect(() => {
    refresh();
  }, []);

  async function refresh() {
    setLoading(true);
    try {
      setItems(await api.models());
    } catch (requestError) {
      setError(requestError instanceof Error ? requestError.message : String(requestError));
    } finally {
      setLoading(false);
    }
  }

  function update(patch: Partial<typeof emptyForm>) {
    setForm((current) => ({ ...current, ...patch }));
  }

  async function save() {
    if (!form.name || !form.model) {
      setError("Name and Model ID are required");
      return;
    }
    setError("");
    try {
      const { apiKey: submittedApiKey, inputPricePerMillionTokens, outputPricePerMillionTokens, ...editable } = form;
      const body: Record<string, unknown> = {
        ...editable,
        inputPricePerMillionTokens: inputPricePerMillionTokens === "" ? null : Number(inputPricePerMillionTokens),
        outputPricePerMillionTokens: outputPricePerMillionTokens === "" ? null : Number(outputPricePerMillionTokens),
        requestOptionsJson: form.requestOptionsJson || null,
        ...(submittedApiKey ? { apiKey: submittedApiKey } : {}),
      };
      if (editingId) await api.updateModel(editingId, body);
      else await api.createModel(body);
      setShowForm(false);
      setEditingId(null);
      setForm(emptyForm);
      await refresh();
    } catch (requestError) {
      setError(requestError instanceof Error ? requestError.message : String(requestError));
    }
  }

  async function testModel(id: string, key: string) {
    setTestingId(id);
    try {
      const result = await api.testModel(id, key);
      setNotice(result.ok ? `连接成功：${result.content}` : `连接失败：${result.message}`);
      setTesting(null);
      setTestKey("");
    } catch (requestError) {
      setNotice(requestError instanceof Error ? requestError.message : String(requestError));
    } finally {
      setTestingId(null);
    }
  }

  function edit(item: ModelSummary) {
    setEditingId(item.id);
    setError("");
    setForm({
      ...emptyForm,
      name: item.name || "",
      provider: item.provider || "openai_compatible",
      baseUrl: item.baseUrl || "",
      model: item.model || "",
      contextWindow: item.contextWindow || 128000,
      enabled: item.enabled !== false,
      active: Boolean(item.active),
      supportsTools: item.supportsTools !== false,
      supportsStreaming: item.supportsStreaming !== false,
      supportsVision: Boolean(item.supportsVision),
      timeoutSeconds: item.timeoutSeconds || 120,
      requestOptionsJson: item.requestOptionsJson || "",
      inputPricePerMillionTokens: item.inputPricePerMillionTokens?.toString() ?? "",
      outputPricePerMillionTokens: item.outputPricePerMillionTokens?.toString() ?? "",
    });
    setShowForm(true);
  }

  return (
    <div className="p-6">
      <PageHeader
        title="Models"
        actions={
          <Button
            onClick={() => {
              setForm(emptyForm);
              setEditingId(null);
              setShowForm(true);
            }}
          >
            <Plus />
            New Model
          </Button>
        }
      />
      {notice ? (
        <div className="mb-3 flex items-center justify-between rounded-lg border bg-card px-3 py-2 text-sm">
          <span>{notice}</span>
          <Button size="sm" variant="ghost" onClick={() => setNotice("")}>关闭</Button>
        </div>
      ) : null}

      {showForm ? (
        <form
          className="mb-6 grid gap-4 rounded-lg border bg-card p-5 md:grid-cols-2"
          onSubmit={(event) => {
            event.preventDefault();
            void save();
          }}
        >
          <div className="md:col-span-2 font-medium">{editingId ? "Edit Model" : "New Model"}</div>
          {error ? <div className="md:col-span-2 text-sm text-destructive">{error}</div> : null}
          <div className="space-y-1">
            <Label htmlFor="model-name">Name</Label>
            <Input id="model-name" value={form.name} onChange={(event) => update({ name: event.target.value })} />
          </div>
          <div className="space-y-1">
            <Label htmlFor="model-id">Model ID</Label>
            <Input id="model-id" value={form.model} onChange={(event) => update({ model: event.target.value })} />
          </div>
          <div className="space-y-1">
            <Label>Provider</Label>
            <Select value={form.provider} onValueChange={(value) => update({ provider: value })}>
              <SelectTrigger className="w-full">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value="deepseek">DeepSeek</SelectItem>
                <SelectItem value="openai">OpenAI</SelectItem>
                <SelectItem value="openai_compatible">OpenAI Compatible</SelectItem>
              </SelectContent>
            </Select>
          </div>
          <div className="space-y-1">
            <Label htmlFor="base-url">Base URL</Label>
            <Input id="base-url" value={form.baseUrl} onChange={(event) => update({ baseUrl: event.target.value })} />
          </div>
          <div className="space-y-1">
            <Label htmlFor="api-key">API Key</Label>
            <Input
              id="api-key"
              type="password"
              value={form.apiKey}
              onChange={(event) => update({ apiKey: event.target.value })}
            />
          </div>
          <div className="space-y-1">
            <Label htmlFor="context-window">Context Window</Label>
            <Input
              id="context-window"
              type="number"
              value={form.contextWindow}
              onChange={(event) => update({ contextWindow: Number(event.target.value) })}
            />
          </div>
          <div className="space-y-1 md:col-span-2">
            <Label htmlFor="request-options">Request Options JSON</Label>
            <Textarea
              id="request-options"
              className="resize-none font-mono"
              rows={3}
              value={form.requestOptionsJson}
              onChange={(event) => update({ requestOptionsJson: event.target.value })}
            />
          </div>
          <div className="space-y-1"><Label htmlFor="input-price">输入价格（美元 / 百万 Token）</Label><Input id="input-price" type="number" min="0" step="any" placeholder="未配置" value={form.inputPricePerMillionTokens} onChange={(event) => update({ inputPricePerMillionTokens: event.target.value })} /></div>
          <div className="space-y-1"><Label htmlFor="output-price">输出价格（美元 / 百万 Token）</Label><Input id="output-price" type="number" min="0" step="any" placeholder="未配置" value={form.outputPricePerMillionTokens} onChange={(event) => update({ outputPricePerMillionTokens: event.target.value })} /></div>
          <p className="text-xs text-muted-foreground md:col-span-2">价格仅用于估算后续调用费用，不会重新计算历史用量。留空表示未知。</p>
          <div className="flex flex-wrap gap-4 md:col-span-2 text-sm">
            {([
              ["enabled", "Enabled"],
              ["active", "Active"],
              ["supportsTools", "Tools"],
              ["supportsStreaming", "Streaming"],
              ["supportsVision", "Vision"],
            ] as const).map(([key, label]) => (
              <label key={key} className="flex items-center gap-2">
                <input type="checkbox" checked={form[key]} onChange={(event) => update({ [key]: event.target.checked })} />
                {label}
              </label>
            ))}
          </div>
          <div className="flex gap-2 md:col-span-2">
            <Button type="submit">
              <Check />
              Save
            </Button>
            <Button type="button" variant="outline" onClick={() => setShowForm(false)}>
              Cancel
            </Button>
          </div>
        </form>
      ) : null}

      {loading ? (
        <div className="py-12 text-center text-sm text-muted-foreground">Loading...</div>
      ) : items.length === 0 && !showForm ? (
        <PageEmpty title="No models" description="Add a model to start chatting" />
      ) : (
        <ResourceGrid>
          {items.map((item) => (
            <div key={item.id} className="rounded-lg border bg-card p-4">
              <div className="flex items-center justify-between gap-3">
                <div className="font-medium">{item.name || item.model}</div>
                <div className="flex gap-1">
                  {item.active ? <Badge>active</Badge> : null}
                  {item.apiKeyConfigured ? <Badge variant="secondary">key set</Badge> : null}
                </div>
              </div>
              <div className="mt-1 text-sm text-muted-foreground">
                {item.provider} · {item.model}
              </div>
              <div className="mt-2 text-xs text-muted-foreground">
                {item.contextWindow || 0} ctx · {item.failoverPolicy || "any_failure"}
              </div>
              <div className="mt-3 flex flex-wrap gap-2">
                <Button size="sm" variant="outline" onClick={() => api.activateModel(item.id).then(refresh)}>
                  <Zap />
                  Activate
                </Button>
                <Button size="sm" variant="outline" onClick={() => edit(item)}>Edit</Button>
                <Button size="sm" variant="outline" disabled={testingId === item.id} onClick={() => { setTestKey(""); setTesting(item); }}>
                  Test
                </Button>
                <Button
                  size="sm"
                  variant="ghost"
                  onClick={() => {
                    setDeleteTarget(item);
                  }}
                >
                  <Trash2 />
                </Button>
              </div>
            </div>
          ))}
        </ResourceGrid>
      )}
      <div className="mt-4 flex items-center gap-2 text-xs text-muted-foreground">
        <Cpu className="size-4" />
        浅色 shadcn 控制台 · React 版本
      </div>
      <PromptDialog
        open={Boolean(testing)}
        title="测试模型连接"
        description={testing ? `为 ${testing.name || testing.model} 提供临时 API Key。密钥只用于本次测试。` : undefined}
        placeholder="API Key"
        inputType="password"
        value={testKey}
        onValueChange={setTestKey}
        onOpenChange={(open) => {
          if (!open) {
            setTesting(null);
            setTestKey("");
          }
        }}
        onSubmit={async () => {
          if (testing) await testModel(testing.id, testKey);
        }}
      />
      <ConfirmDialog
        open={Boolean(deleteTarget)}
        title="删除这个模型？"
        description={deleteTarget ? `${deleteTarget.name || deleteTarget.model} 将从模型配置中移除。` : undefined}
        confirmLabel="删除模型"
        destructive
        onOpenChange={(open) => !open && setDeleteTarget(null)}
        onConfirm={async () => {
          if (deleteTarget) {
            await api.deleteModel(deleteTarget.id);
            setDeleteTarget(null);
            await refresh();
          }
        }}
      />
    </div>
  );
}
