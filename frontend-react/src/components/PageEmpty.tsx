type Props = {
  title: string;
  description: string;
};

export function PageEmpty({ title, description }: Props) {
  return (
    <div className="rounded-lg border border-dashed py-12 text-center">
      <div className="font-medium text-foreground">{title}</div>
      <p className="mt-1 text-sm text-muted-foreground">{description}</p>
    </div>
  );
}
