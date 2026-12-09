import { ChangeDetectionStrategy, Component, effect, ElementRef, input, output, signal, viewChild } from '@angular/core';
import { form, FormField, maxLength, required, schema, submit } from '@angular/forms/signals';
import { CreateProjectCreationRequestInput } from '@app/vaults/models/project-request';

interface RequestFormModel {
  name: string;
  description: string;
  reason: string;
}

@Component({
  selector: 'app-project-request-dialog',
  imports: [FormField],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './project-request-dialog.html',
})
export class ProjectRequestDialog {
  readonly saving = input(false);
  readonly error = input<string | null>(null);

  readonly submitted = output<CreateProjectCreationRequestInput>();
  readonly closed = output<void>();

  private readonly dialog = viewChild.required<ElementRef<HTMLDialogElement>>('dialog');

  protected readonly model = signal<RequestFormModel>({ name: '', description: '', reason: '' });

  protected readonly form = form(
    this.model,
    schema<RequestFormModel>((path) => {
      required(path.name);
      maxLength(path.name, 100);
      maxLength(path.description, 500);
      maxLength(path.reason, 500);
    }),
  );

  constructor() {
    effect(() => {
      const el = this.dialog().nativeElement;
      if (!el.open) el.showModal();
    });
  }

  protected async save(): Promise<void> {
    await submit(this.form, async () => {
      const { name, description, reason } = this.model();
      this.submitted.emit({
        name: name.trim(),
        description: description.trim() === '' ? null : description.trim(),
        reason: reason.trim() === '' ? null : reason.trim(),
      });
    });
  }
}
