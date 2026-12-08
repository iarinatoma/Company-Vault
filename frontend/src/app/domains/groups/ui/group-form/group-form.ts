import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  ElementRef,
  input,
  linkedSignal,
  output,
  viewChild,
} from '@angular/core';
import { form, FormField, maxLength, required, schema, submit } from '@angular/forms/signals';
import { Group, GroupInput } from '@app/groups/models/group';

interface GroupFormModel {
  name: string;
  description: string;
}

/** Modal dialog to create (`group` is null) or rename a group. Emits the input; the parent saves. */
@Component({
  selector: 'app-group-form',
  imports: [FormField],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './group-form.html',
})
export class GroupForm {
  readonly group = input<Group | null>(null);
  readonly saving = input(false);
  readonly error = input<string | null>(null);

  readonly submitted = output<GroupInput>();
  readonly closed = output<void>();

  private readonly dialog = viewChild.required<ElementRef<HTMLDialogElement>>('dialog');

  protected readonly isCreate = computed(() => this.group() === null);

  protected readonly model = linkedSignal<GroupFormModel>(() => ({
    name: this.group()?.name ?? '',
    description: this.group()?.description ?? '',
  }));

  protected readonly form = form(
    this.model,
    schema<GroupFormModel>((path) => {
      required(path.name);
      maxLength(path.name, 100);
      maxLength(path.description, 500);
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
      const { name, description } = this.model();
      this.submitted.emit({
        name: name.trim(),
        description: description.trim() === '' ? null : description.trim(),
      });
    });
  }
}
