import { Button } from '@/components/ui/button';
import { Dialog, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog';
import type { ClosingQuestion } from '@/lib/closingQuestion';

interface ClosingDialogProps {
  question: ClosingQuestion;
  onConfirm: () => void;
  onClose: () => void;
}

export function ClosingDialog({ question, onConfirm, onClose }: ClosingDialogProps) {
  return (
    <Dialog open role="alertdialog" onOpenChange={(open) => { if (!open) onClose(); }} contentClassName="max-w-md">
      <DialogHeader>
        <DialogTitle>{question.title}</DialogTitle>
        <DialogDescription>{question.message}</DialogDescription>
      </DialogHeader>
      <DialogFooter className="gap-2">
        <Button type="button" variant="outline" onClick={onClose}>{question.dismiss}</Button>
        <Button type="button" variant={question.destructive ? 'destructive' : 'default'} onClick={() => { onClose(); onConfirm(); }}>{question.confirm}</Button>
      </DialogFooter>
    </Dialog>
  );
}
