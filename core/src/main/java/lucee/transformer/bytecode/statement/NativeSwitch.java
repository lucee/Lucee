/**
 * Copyright (c) 2014, the Railo Company Ltd.
 * Copyright (c) 2015, Lucee Association Switzerland
 *
 * This library is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either 
 * version 2.1 of the License, or (at your option) any later version.
 * 
 * This library is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 * Lesser General Public License for more details.
 * 
 * You should have received a copy of the GNU Lesser General Public 
 * License along with this library.  If not, see <http://www.gnu.org/licenses/>.
 * 
 */
package lucee.transformer.bytecode.statement;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import org.objectweb.asm.Label;
import org.objectweb.asm.commons.GeneratorAdapter;

import lucee.runtime.type.Array;
import lucee.runtime.type.ArrayImpl;
import lucee.runtime.type.Struct;
import lucee.runtime.type.StructImpl;
import lucee.runtime.type.util.KeyConstants;
import lucee.transformer.Body;
import lucee.transformer.Factory;
import lucee.transformer.Position;
import lucee.transformer.TransformerException;
import lucee.transformer.bytecode.BytecodeContext;
import lucee.transformer.statement.HasBodies;
import lucee.transformer.statement.Statement;

public final class NativeSwitch extends StatementBaseNoFinal implements FlowControlBreak, FlowControlContinue, HasBodies {

	public static final short LOCAL_REF = 0;
	public static final short ARG_REF = 1;
	public static final short PRIMITIVE = 1;

	private final int value;
	private Label end;
	private Statement defaultCase;
	// position of the default case within the cases (-1 or >= cases.size(): after the last case)
	private int defaultIndex = -1;
	List<Case> cases = new ArrayList<Case>();
	private Label[] labels = new Label[0];
	private int[] values = new int[0];
	private short type;

	public NativeSwitch(Factory f, int value, short type, Position start, Position end) {
		super(f, start, end);
		this.value = value;
		this.type = type;
	}

	@Override
	public void _writeOut(BytecodeContext bc) throws TransformerException {
		end = new Label();
		GeneratorAdapter adapter = bc.getAdapter();

		if (type == LOCAL_REF) adapter.loadLocal(value);
		else if (type == ARG_REF) adapter.loadArg(value);
		else adapter.push(value);

		Label beforeDefault = new Label();
		adapter.visitLookupSwitchInsn(beforeDefault, values, labels);

		Iterator<Case> it = cases.iterator();
		Case c;
		int index = 0;
		boolean defaultDone = false;
		while (it.hasNext()) {
			c = it.next();
			// a default case in front of other cases, written in source order so fall through works as written
			if (!defaultDone && index++ == defaultIndex) {
				adapter.visitLabel(beforeDefault);
				if (defaultCase != null) defaultCase.writeOut(bc);
				defaultDone = true;
			}
			adapter.visitLabel(c.label);
			// Don't emit case wrapper lines - the body statements have their own line numbers.
			// Emitting start/end here causes bytecode position conflicts since no instructions
			// are generated between the case label and the first body statement.
			c.body.writeOut(bc);
			if (c.doBreak) {
				adapter.goTo(end);
			}
		}

		if (!defaultDone) {
			adapter.visitLabel(beforeDefault);
			if (defaultCase != null) defaultCase.writeOut(bc);
		}
		adapter.visitLabel(end);

	}

	public void addCase(int value, Statement body, Position start, Position end, boolean doBreak) {

		Case nc = new Case(value, body, start, end, doBreak);

		Label[] labelsTmp = new Label[cases.size() + 1];
		int[] valuesTmp = new int[cases.size() + 1];

		int count = 0;
		boolean hasAdd = false;
		for (int i = 0; i < labels.length; i++) {
			if (!hasAdd && nc.value < values[i]) {
				labelsTmp[count] = nc.label;
				valuesTmp[count] = nc.value;
				count++;
				hasAdd = true;
			}
			labelsTmp[count] = labels[i];
			valuesTmp[count] = values[i];
			count++;
		}
		if (!hasAdd) {
			labelsTmp[labels.length] = nc.label;
			valuesTmp[values.length] = nc.value;
		}
		labels = labelsTmp;
		values = valuesTmp;

		cases.add(nc);
	}

	public void addDefaultCase(Statement defaultStatement) {
		addDefaultCase(defaultStatement, -1);
	}

	/**
	 * @param defaultStatement body of the default case
	 * @param index number of cases in front of the default case, -1 for after the last case
	 */
	public void addDefaultCase(Statement defaultStatement, int index) {
		this.defaultCase = defaultStatement;
		this.defaultIndex = index;
	}

	class Case {

		public boolean doBreak;
		private int value;
		private Statement body;
		private Label label = new Label();
		private Position startPos;
		private Position endPos;

		public Case(int value, Statement body, Position startline, Position endline, boolean doBreak) {
			this.value = value;
			this.body = body;
			this.startPos = startline;
			this.endPos = endline;
			this.doBreak = doBreak;
		}

	}

	/**
	 *
	 * @see lucee.transformer.statement.FlowControl#getLabel()
	 */
	@Override
	public Label getBreakLabel() {
		return end;
	}

	/**
	 *
	 * @see lucee.transformer.statement.FlowControl#getLabel()
	 */
	@Override
	public Label getContinueLabel() {
		return end;
	}

	/**
	 * @see lucee.transformer.statement.HasBodies#getBodies()
	 */
	@Override
	public Body[] getBodies() {
		if (cases == null) {
			if (defaultCase != null) return new Body[] { (Body) defaultCase };
			return new Body[] {};
		}

		int len = cases.size(), count = 0;
		if (defaultCase != null) len++;
		Body[] bodies = new Body[len];
		Case c;
		Iterator<Case> it = cases.iterator();
		while (it.hasNext()) {
			c = it.next();
			bodies[count++] = (Body) c.body;
		}
		if (defaultCase != null) bodies[count++] = (Body) defaultCase;

		return bodies;
	}

	@Override
	public String getLabel() {
		return null;
	}

	@Override
	public void dump(Struct sct) {
		super.dump(sct);
		sct.setEL(KeyConstants._type, "SwitchStatement");

		// discriminant
		{
			Struct discriminant = new StructImpl(StructImpl.TYPE_LINKED_NOT_SYNC, 8);
			getFactory().createLitInteger(value).dump(discriminant);
			sct.setEL(KeyConstants._discriminant, discriminant);
		}
		Array arrCases = new ArrayImpl(8, false);
		sct.setEL(KeyConstants._cases, arrCases);
		// cases
		if (cases != null && cases.size() > 0) {
			for (Case c: cases) {
				Struct sctCase = new StructImpl(StructImpl.TYPE_LINKED_NOT_SYNC, 8);
				sctCase.setEL(KeyConstants._type, "SwitchCase");

				// test
				Struct sctTest = new StructImpl(StructImpl.TYPE_LINKED_NOT_SYNC, 8);
				getFactory().createLitInteger(c.value).dump(sctTest);
				sctCase.setEL(KeyConstants._test, sctTest);

				// consequent
				Struct sctConsequent = new StructImpl(StructImpl.TYPE_LINKED_NOT_SYNC, 8);
				c.body.dump(sctConsequent);
				sctCase.setEL(KeyConstants._consequent, sctConsequent);

				arrCases.appendEL(sctCase);

			}
		}
		// default
		if (defaultCase != null) {
			Struct sctCase = new StructImpl(StructImpl.TYPE_LINKED_NOT_SYNC, 8);
			sctCase.setEL(KeyConstants._type, "SwitchCase");

			// test
			sctCase.setEL(KeyConstants._test, null);

			// consequent
			Struct sctConsequent = new StructImpl(StructImpl.TYPE_LINKED_NOT_SYNC, 8);
			defaultCase.dump(sctConsequent);
			sctCase.setEL(KeyConstants._consequent, sctConsequent);

			arrCases.appendEL(sctCase);
		}
	}
}